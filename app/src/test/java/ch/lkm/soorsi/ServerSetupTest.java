package ch.lkm.soorsi;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.google.android.material.textfield.TextInputLayout;

import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.function.BooleanSupplier;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

/** Connecting a Copywraith server in the settings. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 31, qualifiers = "w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ServerSetupTest {
    private FakeCopywraith server;
    private org.robolectric.android.controller.ActivityController<MainActivity> controller;
    private MainActivity activity;

    @Before public void open() throws Exception {
        server = new FakeCopywraith();
        controller = Robolectric.buildActivity(MainActivity.class).setup();
        activity = controller.get();
    }

    @After public void close() {
        controller.close();
        server.close();
    }

    private void await(BooleanSupplier done) throws Exception {
        for (int i = 0; i < 500 && !done.getAsBoolean(); i++) {
            Thread.sleep(10);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertTrue(done.getAsBoolean());
    }

    private Preferences prefs() { return new Preferences(activity); }
    private Button button() { return activity.findViewById(R.id.copywraith); }

    private AlertDialog dialog() {
        button().performClick();
        shadowOf(Looper.getMainLooper()).idle();
        return (AlertDialog) ShadowDialog.getLatestDialog();
    }

    private static TextInputLayout box(AlertDialog dialog, int id) {
        return (TextInputLayout) dialog.findViewById(id).getTag();
    }

    private static String error(AlertDialog dialog, int id) {
        CharSequence error = box(dialog, id).getError();
        return error == null ? null : error.toString();
    }

    private static void fill(AlertDialog dialog, String address, String password) {
        ((EditText) dialog.findViewById(R.id.server_address)).setText(address);
        ((EditText) dialog.findViewById(R.id.server_password)).setText(password);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
    }

    private boolean says(int id, Object... values) {
        return find(activity.findViewById(android.R.id.content), activity.getString(id, values));
    }

    private static boolean find(View root, String text) {
        if (root instanceof TextView view && text.contentEquals(view.getText())) return true;
        if (root instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) if (find(group.getChildAt(i), text)) return true;
        }
        return false;
    }

    @Test public void connectsAndDisconnects() throws Exception {
        assertTrue(says(R.string.privacy));
        AlertDialog dialog = dialog();
        fill(dialog, server.url().substring("http://".length()), FakeCopywraith.PASSWORD);
        Button connect = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        assertFalse(connect.isEnabled());
        assertEquals(activity.getString(R.string.connecting), connect.getText().toString());
        assertNull("not before the server answers", prefs().copywraith());
        await(() -> !dialog.isShowing());
        assertEquals(server.client(), prefs().copywraith());
        assertEquals(activity.getString(R.string.copywraith_disconnect), button().getText().toString());
        assertTrue(says(R.string.copywraith_connected, server.url().substring("http://".length())));
        assertTrue(says(R.string.privacy_connected));
        assertFalse(says(R.string.privacy));
        button().performClick();
        assertNull(prefs().copywraith());
        assertFalse(activity.getSharedPreferences("keyboard", Context.MODE_PRIVATE).getAll().toString()
                .contains(FakeCopywraith.PASSWORD));
        assertTrue(says(R.string.privacy));
    }

    @Test public void saysWhatIsWrongBesideTheField() throws Exception {
        AlertDialog dialog = dialog();
        Button connect = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        fill(dialog, "my server", "");
        assertEquals(activity.getString(R.string.server_address_invalid), error(dialog, R.id.server_address));
        assertEquals(activity.getString(R.string.server_password_missing), error(dialog, R.id.server_password));
        assertEquals(List.of(), server.requests);

        fill(dialog, server.url(), "wrong");
        assertNull(error(dialog, R.id.server_address));
        await(connect::isEnabled);
        assertEquals(activity.getString(R.string.server_denied), error(dialog, R.id.server_password));
        assertEquals("the address stays", server.url(),
                ((EditText) dialog.findViewById(R.id.server_address)).getText().toString());

        server.refuse = 403;
        fill(dialog, server.url(), "whatever");
        await(connect::isEnabled);
        assertEquals(activity.getString(R.string.server_not_set_up), error(dialog, R.id.server_address));
        assertNull(error(dialog, R.id.server_password));

        server.page = "<html>Router</html>";
        fill(dialog, server.url(), "whatever");
        await(connect::isEnabled);
        assertEquals(activity.getString(R.string.server_unknown), error(dialog, R.id.server_address));

        server.close();
        fill(dialog, server.url(), "whatever");
        await(connect::isEnabled);
        assertEquals(activity.getString(R.string.server_unreachable), error(dialog, R.id.server_address));
        assertNull(prefs().copywraith());
        dialog.dismiss();
    }

    @Test public void cancellingWhileConnectingSavesNothing() throws Exception {
        server.hold = new java.util.concurrent.CountDownLatch(1);
        AlertDialog dialog = dialog();
        fill(dialog, server.url(), FakeCopywraith.PASSWORD);
        await(() -> !server.requests.isEmpty());
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        server.hold.countDown();
        Thread.sleep(300);
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(prefs().copywraith());
    }

    @Test public void doneOnTheKeyboardConnects() throws Exception {
        AlertDialog dialog = dialog();
        ((EditText) dialog.findViewById(R.id.server_address)).setText(server.url());
        EditText password = dialog.findViewById(R.id.server_password);
        password.setText(FakeCopywraith.PASSWORD);
        password.onEditorAction(EditorInfo.IME_ACTION_DONE);
        await(() -> prefs().copywraith() != null);
    }

    @Test public void rotationKeepsTheAddressButNeverStoresThePassword() {
        AlertDialog dialog = dialog();
        ((EditText) dialog.findViewById(R.id.server_address)).setText("nas:3742");
        ((EditText) dialog.findViewById(R.id.server_password)).setText("typed-secret");
        Bundle state = new Bundle();
        controller.saveInstanceState(state);
        android.os.Parcel parcel = android.os.Parcel.obtain();
        state.writeToParcel(parcel, 0);
        byte[] bytes = parcel.marshall();
        parcel.recycle();
        for (var set : List.of(java.nio.charset.StandardCharsets.UTF_8, java.nio.charset.StandardCharsets.UTF_16LE)) {
            assertFalse(new String(bytes, set).contains("typed-secret"));
        }
        controller.pause().stop().destroy();
        controller = Robolectric.buildActivity(MainActivity.class).create(state).start().resume();
        AlertDialog restored = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotSame(dialog, restored);
        assertTrue(restored.isShowing());
        assertEquals("nas:3742", ((EditText) restored.findViewById(R.id.server_address)).getText().toString());
    }

    private void picture(String name) throws Exception {
        AlertDialog dialog = dialog();
        fill(dialog, "192.168.1.20:3742", "");
        View view = dialog.getWindow().getDecorView();
        view.measure(View.MeasureSpec.makeMeasureSpec(340, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        view.layout(0, 0, 340, view.getMeasuredHeight());
        Bitmap bitmap = Bitmap.createBitmap(340, view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        new File("build/previews").mkdirs();
        try (var out = new FileOutputStream("build/previews/" + name + ".png")) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        dialog.dismiss();
    }

    @Test public void dialogPreview() throws Exception { picture("server"); }

    @Test @Config(qualifiers = "de-rCH-w360dp-h800dp-mdpi")
    public void germanDialogPreview() throws Exception { picture("server-de"); }
}
