package ch.lkm.soorsi;

import android.text.InputType;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

/** The settings for sharing copies through the user's Copywraith server. */
final class ServerSetup {
    private final MainActivity activity;
    private final Preferences prefs;
    private final Runnable changed;
    private final MaterialButton button;
    private final TextView help;
    private AlertDialog dialog;

    ServerSetup(MainActivity activity, Preferences prefs, LinearLayout body, Runnable changed) {
        this.activity = activity;
        this.prefs = prefs;
        this.changed = changed;
        button = new MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        button.setId(R.id.copywraith);
        button.setMinHeight(Math.round(56 * activity.getResources().getDisplayMetrics().density));
        body.addView(button);
        help = activity.label(body, 0, 14, 0);
        update();
    }

    private void update() {
        Copywraith server = prefs.copywraith();
        button.setText(server == null ? R.string.copywraith_connect : R.string.copywraith_disconnect);
        help.setText(server == null ? activity.getString(R.string.copywraith_help)
                : activity.getString(R.string.copywraith_connected, server.url().replaceFirst("^http://", "")));
        button.setOnClickListener(v -> {
            if (server == null) open("");
            else save(null);
        });
    }

    private void save(Copywraith server) {
        prefs.setCopywraith(server);
        update();
        changed.run();
    }

    /** The typed address while the dialog is open, to bring it back after a rotation. Never the password. */
    String address() {
        if (dialog == null) return null;
        TextView address = dialog.findViewById(R.id.server_address);
        return address == null ? null : address.getText().toString();
    }

    void open(String typed) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int side = Math.round(24 * activity.getResources().getDisplayMetrics().density);
        form.setPadding(side, 0, side, 0);
        TextInputEditText address = activity.privateWord(form, R.string.server_address);
        address.setId(R.id.server_address);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        address.setText(typed);
        TextInputLayout addressBox = (TextInputLayout) address.getTag();
        addressBox.setPlaceholderText("192.168.1.20:3742");
        addressBox.setHelperText(activity.getString(R.string.server_address_help));
        TextInputEditText password = activity.privateWord(form, R.string.server_password);
        password.setId(R.id.server_password);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setImeOptions(EditorInfo.IME_ACTION_DONE);
        TextInputLayout passwordBox = (TextInputLayout) password.getTag();
        passwordBox.setEndIconMode(TextInputLayout.END_ICON_PASSWORD_TOGGLE);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AlertDialog shown = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.copywraith_connect).setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.connect, null).show();
        dialog = shown;
        // A stray tap beside the dialog would lose the typed password.
        shown.setCanceledOnTouchOutside(false);
        shown.setOnDismissListener(d -> { if (dialog == shown) dialog = null; });
        Button connect = shown.getButton(AlertDialog.BUTTON_POSITIVE);
        connect.setOnClickListener(v -> {
            String url = Copywraith.address(address.getText().toString());
            addressBox.setError(url == null ? activity.getString(R.string.server_address_invalid) : null);
            boolean empty = password.getText().length() == 0;
            passwordBox.setError(empty ? activity.getString(R.string.server_password_missing) : null);
            if (url == null || empty) return;
            connect.setEnabled(false);
            connect.setText(R.string.connecting);
            Copywraith server = new Copywraith(url, password.getText().toString());
            new Thread(() -> {
                Copywraith.Status status = server.check();
                activity.runOnUiThread(() -> {
                    // Cancelled, or gone with the activity. The dismiss listener would tell too late.
                    if (!shown.isShowing()) return;
                    if (status == Copywraith.Status.OK) {
                        shown.dismiss();
                        save(server);
                        return;
                    }
                    connect.setEnabled(true);
                    connect.setText(R.string.connect);
                    boolean denied = status == Copywraith.Status.DENIED;
                    TextInputLayout box = denied ? passwordBox : addressBox;
                    box.setError(activity.getString(switch (status) {
                        case DENIED -> R.string.server_denied;
                        case NOT_SET_UP -> R.string.server_not_set_up;
                        case UNREACHABLE -> R.string.server_unreachable;
                        default -> R.string.server_unknown;
                    }));
                    (denied ? password : address).requestFocus();
                });
            }).start();
        });
        password.setOnEditorActionListener((v, action, key) -> {
            // A physical Enter key arrives as a key press instead of the action.
            boolean enter = key != null && key.getKeyCode() == KeyEvent.KEYCODE_ENTER;
            if (action != EditorInfo.IME_ACTION_DONE && !enter) return false;
            if (connect.isEnabled() && (key == null || key.getAction() == KeyEvent.ACTION_DOWN)) connect.performClick();
            return true;
        });
    }

    void close() {
        if (dialog != null) dialog.dismiss();
    }
}
