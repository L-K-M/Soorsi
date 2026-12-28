package ch.lkm.soorsi;

import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONException;

/** Copied text. Recent copies stay in memory for an hour; only pinned clips are saved. */
final class Clips {
    record Clip(String text, boolean pinned) {
        /** The start of the text on one line, short enough to lay out and read aloud. */
        String preview(int length) {
            // Look past a few blank lines without scanning a very long clip.
            boolean whole = text.length() <= 4 * length;
            String line = (whole ? text : text.substring(0, 4 * length)).trim().replaceAll("\\s+", " ");
            if (whole && line.length() <= length) return line;
            int end = Math.min(length, line.length());
            if (end > 0 && Character.isHighSurrogate(line.charAt(end - 1))) end--;
            return line.substring(0, end) + "…";
        }
    }
    private record Copy(String text, long time) {}

    static final long KEEP = 60 * 60 * 1000;
    static final int MAX_RECENT = 20, MAX_LENGTH = 100_000;
    // Public since Android 13. Password managers set the same key on older versions.
    static final String SENSITIVE = "android.content.extra.IS_SENSITIVE";
    private static final String PINNED = "pinned";

    private final ClipboardManager clipboard;
    private final KeyguardManager keyguard;
    private final Preferences prefs;
    private final SharedPreferences data;
    private final Runnable changed;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable expire = this::update;
    private final ClipboardManager.OnPrimaryClipChangedListener listener = () -> read(false);
    private final List<Copy> recent = new ArrayList<>();
    private final List<String> pinned = new ArrayList<>();
    // The listed text that is still on the system clipboard.
    private String current;
    private boolean paused, unlisted, vacant;

    Clips(Context context, Preferences prefs, Runnable changed) {
        clipboard = context.getSystemService(ClipboardManager.class);
        keyguard = context.getSystemService(KeyguardManager.class);
        this.prefs = prefs;
        this.changed = changed;
        data = context.getSharedPreferences("clipboard", Context.MODE_PRIVATE);
        try {
            JSONArray saved = new JSONArray(data.getString(PINNED, "[]"));
            for (int i = 0; i < saved.length(); i++) pinned.add(saved.getString(i));
        } catch (JSONException ignored) {
            // Unreadable pins must not stop the keyboard from opening.
        }
    }

    void start() {
        clipboard.addPrimaryClipChangedListener(listener);
        read(true);
    }

    void stop() {
        clipboard.removePrimaryClipChangedListener(listener);
        main.removeCallbacks(expire);
        recent.clear();
        current = null;
    }

    boolean enabled() { return prefs.clipboard(); }
    void enable() { prefs.setClipboard(true); }

    /** Applies the setting. Turning it off forgets the recent copies at once. */
    void settingChanged() {
        if (enabled()) read(true);
        else {
            recent.clear();
            update();
        }
    }

    /** Leaves out what is copied while a private field is open. */
    void pause(boolean pause) { paused = pause; }

    // Android hides its clipboard on a locked device. Do the same with the copies here.
    boolean locked() { return keyguard.isDeviceLocked(); }

    /** Whether Paste has something to insert, including pictures and private copies. */
    boolean available() {
        try {
            return !vacant && clipboard.hasPrimaryClip();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Whether the clipboard holds something that the list leaves out. */
    boolean unlisted() { return unlisted && available(); }

    /** The latest copy first, because it is usually the one to paste, then the pins, then the rest. */
    List<Clip> items() {
        List<Clip> items = new ArrayList<>();
        if (locked()) return items;
        prune();
        for (Copy copy : recent) items.add(new Clip(copy.text(), false));
        List<Clip> pins = new ArrayList<>();
        for (String text : pinned) pins.add(new Clip(text, true));
        items.addAll(Math.min(1, items.size()), pins);
        return items;
    }

    /** The clipboard as plain text, for editors without a paste command of their own. */
    String text() { return text(primary()); }

    void pin(String text) {
        recent.removeIf(copy -> copy.text().equals(text));
        pinned.remove(text);
        pinned.add(0, text);
        save();
    }

    // The clip returns to the recent copies, so a slip on the pin can be taken back.
    void unpin(String text) {
        if (!pinned.remove(text)) return;
        recent.add(0, new Copy(text, SystemClock.elapsedRealtime()));
        save();
    }

    void remove(String text) {
        if (text.equals(current)) empty();
        recent.removeIf(copy -> copy.text().equals(text));
        update();
    }

    /** Forgets every recent copy, including the one on the clipboard. */
    void clear() {
        if (current != null && !pinned.contains(current)) empty();
        recent.clear();
        update();
    }

    private void save() {
        data.edit().putString(PINNED, new JSONArray(pinned).toString()).apply();
        update();
    }

    // Phone makers change the clipboard service. Its errors must not take the keyboard down.
    private void empty() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) clipboard.clearPrimaryClip();
            else clipboard.setPrimaryClip(ClipData.newPlainText("", ""));
        } catch (RuntimeException ignored) {
            // The copy still leaves the list.
        }
    }

    private void update() {
        prune();
        changed.run();
    }

    private void prune() {
        long now = SystemClock.elapsedRealtime();
        recent.removeIf(copy -> now - copy.time() >= KEEP);
        while (recent.size() > MAX_RECENT) recent.remove(recent.size() - 1);
        // A copy can outlive its place in the list. Android before 13 never empties the clipboard.
        if (current != null && !pinned.contains(current)
                && recent.stream().noneMatch(copy -> copy.text().equals(current))) {
            current = null;
            unlisted = true;
        }
        main.removeCallbacks(expire);
        long oldest = now;
        for (Copy copy : recent) oldest = Math.min(oldest, copy.time());
        if (!recent.isEmpty()) main.postDelayed(expire, KEEP - (now - oldest));
    }

    private ClipData primary() {
        try {
            return clipboard.getPrimaryClip();
        } catch (RuntimeException e) {
            return null; // The copying app can be gone, or the clip too large to hand over.
        }
    }

    private static String text(ClipData clip) {
        CharSequence text = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText();
        return text == null ? null : text.toString();
    }

    private static boolean sensitive(ClipData clip) {
        PersistableBundle extras = clip.getDescription().getExtras();
        return extras != null && extras.getBoolean(SENSITIVE);
    }

    private void read(boolean existing) {
        ClipData clip = primary();
        if (clip == null && locked()) return;
        String text = text(clip);
        // An app that empties the clipboard, as password managers do, takes its copy back from the list.
        vacant = clip == null || text != null && text.isEmpty();
        if (vacant) {
            recent.removeIf(copy -> copy.text().equals(current));
            current = null;
            unlisted = false;
            update();
            return;
        }
        long copied = clip.getDescription().getTimestamp();
        long age = existing && copied > 0 ? Math.max(0, System.currentTimeMillis() - copied) : 0;
        unlisted = !enabled() || paused || text == null || text.isBlank() || text.length() > MAX_LENGTH
                || sensitive(clip) || age >= KEEP;
        current = unlisted ? null : text;
        if (!unlisted && !pinned.contains(text)) {
            recent.removeIf(copy -> copy.text().equals(text));
            recent.add(0, new Copy(text, SystemClock.elapsedRealtime() - age));
        }
        update();
    }
}
