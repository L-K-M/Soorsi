package ch.lkm.soorsi;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Holds the document URI and sender selection only while the import is in progress. */
final class ChatImport {
    static final int PICK = 104;

    /** What a configuration change must carry over so no selection is lost. */
    record Pending(Uri uri, String sender, Map<String, Integer> words, boolean editing, boolean[] checked, boolean truncated) {}

    private final Activity activity;
    private final Preferences prefs;
    private final MaterialButton pick, manage;
    private final TextView status;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private AlertDialog dialog;
    private AlertDialog confirmation;
    private boolean closed, reading, editing, truncated;
    private Uri uri;
    private String sender;
    private Map<String, Integer> words;
    private final SharedPreferences.OnSharedPreferenceChangeListener changed = (data, key) -> {
        if (Preferences.LEARNED.equals(key)) updateCount();
    };

    ChatImport(Activity activity, Preferences prefs, LinearLayout body) {
        this.activity = activity;
        this.prefs = prefs;
        pick = new MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        pick.setText(R.string.pick_chat);
        pick.setMinHeight(dp(56));
        pick.setOnClickListener(v -> pickFile());
        manage = new MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        manage.setMinHeight(dp(56));
        manage.setOnClickListener(v -> review(prefs.learned(), true));
        body.addView(manage);
        status = new TextView(activity);
        status.setTextColor(activity.getColor(R.color.muted));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        prefs.listen(changed);
        updateCount();
    }

    void addPicker(LinearLayout body) {
        body.addView(pick);
        body.addView(status);
    }

    private int dp(int value) {
        return Math.round(activity.getResources().getDisplayMetrics().density * value);
    }

    private void updateCount() {
        int size = prefs.learned().size();
        manage.setVisibility(size == 0 ? View.GONE : View.VISIBLE);
        manage.setText(activity.getString(R.string.review_saved, size));
        if (pick.isEnabled()) status.setVisibility(View.GONE);
    }

    private void pickFile() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*").putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/plain", "application/zip",
                        "application/x-zip-compressed", "application/octet-stream"});
        try {
            activity.startActivityForResult(intent, PICK);
        } catch (ActivityNotFoundException e) {
            message(R.string.no_picker);
        }
    }

    private void message(int id) {
        status.setText(id);
        status.setVisibility(View.VISIBLE);
    }

    void open(Uri uri) {
        if (uri == null || !"content".equals(uri.getScheme())) {
            message(R.string.no_chat);
            return;
        }
        read(uri, null);
    }

    private void read(Uri uri, String sender) {
        this.uri = uri;
        this.sender = sender;
        this.words = null;
        reading = true;
        pick.setEnabled(false);
        manage.setEnabled(false);
        message(R.string.reading);
        worker.execute(() -> {
            try (InputStream input = activity.getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IOException();
                WhatsApp.Result result = WhatsApp.read(input, sender);
                activity.runOnUiThread(() -> {
                    if (closed || activity.isFinishing()) return;
                    finishReading();
                    truncated = result.truncated();
                    if (sender == null) {
                        String[] names = result.senders().toArray(new String[0]);
                        dialog = new MaterialAlertDialogBuilder(activity)
                                .setTitle(truncated ? R.string.sender_limit : R.string.sender)
                                .setItems(names, (d, i) -> read(uri, names[i]))
                                .setNegativeButton(android.R.string.cancel, null).show();
                        dialog.setOnDismissListener(d -> {
                            if (dialog != d) return;
                            dialog = null;
                            // The dismiss also fires when a sender was picked, by which time
                            // the fields have moved on; only a real cancel releases the file.
                            if (ChatImport.this.sender == null && ChatImport.this.words == null) release();
                        });
                    } else if (result.words().isEmpty()) {
                        release();
                        message(R.string.no_words);
                    }
                    else review(result.words(), false);
                });
            } catch (WhatsApp.ParseException e) {
                // Typed parser failure: map the reason to a specific, accurate message.
                int reason = switch (e.reason) {
                    case FILE_TOO_LARGE -> R.string.import_too_large;
                    case INFLATED_TOO_LARGE -> R.string.import_inflated_too_large;
                    case AMBIGUOUS -> R.string.import_ambiguous;
                    case NO_MESSAGES -> R.string.import_no_messages;
                    case SENDER_MISSING -> R.string.import_sender_missing;
                };
                activity.runOnUiThread(() -> {
                    if (closed || activity.isFinishing()) return;
                    finishReading();
                    release();
                    message(reason);
                });
            } catch (IOException | RuntimeException e) {
                // External/provider failure. Keep the generic message so no provider
                // detail (which can include private document names) leaks into the UI,
                // even if the exception text happens to match one of our reasons.
                activity.runOnUiThread(() -> {
                    if (closed || activity.isFinishing()) return;
                    finishReading();
                    release();
                    message(R.string.no_chat);
                });
            }
        });
    }

    /** Snapshot for a configuration change; null when nothing is in progress. */
    Pending retain() {
        if (closed) return null;
        if (dialog != null && words != null) {
            ListView rows = dialog.getListView();
            boolean[] checked = new boolean[rows.getCount()];
            for (int i = 0; i < checked.length; i++) checked[i] = rows.isItemChecked(i);
            return new Pending(uri, sender, words, editing, checked, truncated);
        }
        // Only a live read or an open sender picker is pending; a failed or finished
        // import has released its state and must not be retried after rotation.
        if (reading || (dialog != null && uri != null && words == null)) {
            return new Pending(uri, sender, null, false, null, false);
        }
        return null;
    }

    // A finished, failed or dismissed import keeps nothing to restore.
    private void release() {
        uri = null;
        sender = null;
        words = null;
        editing = false;
        truncated = false;
    }

    void restore(Pending pending) {
        if (pending == null || closed) return;
        if (pending.words() != null) {
            uri = pending.uri();
            sender = pending.sender();
            truncated = pending.truncated();
            review(pending.words(), pending.editing());
            ListView rows = dialog.getListView();
            boolean[] checked = pending.checked();
            for (int i = 0; i < checked.length && i < rows.getCount(); i++) {
                rows.setItemChecked(i, checked[i]);
            }
            updateButtons(dialog, pending.editing());
        } else if (pending.uri() != null) {
            read(pending.uri(), pending.sender());
        }
    }

    private void finishReading() {
        dialog = null;
        reading = false;
        pick.setEnabled(true);
        manage.setEnabled(true);
        status.setVisibility(View.GONE);
    }

    private void review(Map<String, Integer> available, boolean editing) {
        this.words = available;
        this.editing = editing;
        String[] keys = available.keySet().toArray(new String[0]);
        String[] labels = new String[keys.length];
        for (int i = 0; i < keys.length; i++) labels[i] = keys[i] + "   ·   " + available.get(keys[i]);
        LinearLayout heading = new LinearLayout(activity);
        heading.setOrientation(LinearLayout.VERTICAL);
        heading.setPadding(dp(24), dp(20), dp(24), dp(8));
        TextView title = new TextView(activity);
        title.setText(editing ? R.string.saved : R.string.review_title);
        title.setTextSize(21);
        title.setTextColor(activity.getColor(R.color.ink));
        heading.addView(title);
        TextView help = new TextView(activity);
        help.setText(editing ? R.string.saved_help : R.string.review_help);
        if (!editing && truncated) help.append(" " + activity.getString(R.string.import_limit));
        help.setTextColor(activity.getColor(R.color.muted));
        help.setPadding(0, dp(8), 0, 0);
        heading.addView(help);
        // Import counts are messages; saved counts are typing uses. Read accordingly.
        ArrayAdapter<String> words = new ArrayAdapter<>(activity, R.layout.import_word, labels) {
            @Override public View getView(int position, View reused, ViewGroup parent) {
                View row = super.getView(position, reused, parent);
                int count = available.get(keys[position]);
                int plural = editing ? R.plurals.saved_word_count : R.plurals.word_count;
                row.setContentDescription(activity.getResources().getQuantityString(plural, count, keys[position], count));
                return row;
            }
        };
        // On narrow screens Material stacks the three actions below the word list.
        AlertDialog list = new MaterialAlertDialogBuilder(activity)
                .setBackgroundInsetTop(dp(24)).setBackgroundInsetBottom(dp(24))
                .setCustomTitle(heading).setAdapter(words, null)
                .setNeutralButton(R.string.choose_all, null)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save, null).show();
        dialog = list;
        list.setOnDismissListener(d -> {
            if (dialog != d) return;
            dialog = null;
            // A dismissed list is no longer pending, whether saved or cancelled.
            release();
        });
        ListView rows = list.getListView();
        rows.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
        if (editing) {
            for (int i = 0; i < keys.length; i++) rows.setItemChecked(i, true);
        }
        rows.setOnItemClickListener((parent, row, index, id) -> updateButtons(list, editing));
        updateButtons(list, editing);
        list.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            boolean on = rows.getCheckedItemCount() != keys.length;
            for (int i = 0; i < keys.length; i++) rows.setItemChecked(i, on);
            updateButtons(list, editing);
        });
        list.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            Map<String, Integer> save = prefs.learned();
            for (int i = 0; i < keys.length; i++) {
                if (editing && !rows.isItemChecked(i)) save.remove(keys[i]);
                if (!editing && rows.isItemChecked(i)) save.merge(keys[i], available.get(keys[i]), Math::max);
            }
            if (editing && save.isEmpty()) {
                confirmation = new MaterialAlertDialogBuilder(activity).setTitle(R.string.forget_all)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.forget, (d, which) -> store(list, save)).show();
                confirmation.setOnDismissListener(d -> confirmation = null);
            } else store(list, save);
        });
    }

    private void store(AlertDialog list, Map<String, Integer> save) {
        prefs.saveLearned(save);
        list.dismiss();
        updateCount();
    }

    private void updateButtons(AlertDialog list, boolean editing) {
        ListView rows = list.getListView();
        int n = rows.getCheckedItemCount();
        list.getButton(AlertDialog.BUTTON_NEUTRAL).setText(
                n == rows.getCount() ? R.string.choose_none : R.string.choose_all);
        if (!editing) {
            var save = list.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setText(activity.getString(R.string.learn_count, n));
            save.setEnabled(n > 0);
        }
    }

    void close() {
        closed = true;
        prefs.stopListening(changed);
        worker.shutdownNow();
        if (confirmation != null) confirmation.dismiss();
        if (dialog != null) dialog.dismiss();
    }
}
