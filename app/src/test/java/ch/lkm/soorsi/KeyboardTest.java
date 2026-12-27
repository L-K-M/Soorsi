package ch.lkm.soorsi;

import static android.view.View.MeasureSpec.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Set;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=31, qualifiers="w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KeyboardTest {
    private ServiceController<SoorsiService> controller;
    private SoorsiService ime;
    private Keyboard keyboard;
    private EditText editor;
    private EditorInfo info;

    @Before public void setUp() {
        controller = Robolectric.buildService(SoorsiService.class).create();
        ime = controller.get();
        keyboard = (Keyboard) ime.onCreateInputView();
        editor = new EditText(ime);
        editor.setInputType(InputType.TYPE_CLASS_TEXT);
        info = new EditorInfo();
        ReflectionHelpers.setField(ime, "mStartedInputConnection", editor.onCreateInputConnection(info));
        ime.onStartInputView(info, false);
    }

    @After public void stop() { controller.destroy(); }

    private View find(View root, String title) {
        if (title.equals(root.getContentDescription())) return root;
        if (root instanceof TextView v && title.contentEquals(v.getText())) return root;
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = find(group.getChildAt(i), title);
                if (match != null) return match;
            }
        }
        return null;
    }

    private void tap(String name) {
        View key = find(keyboard, name);
        assertNotNull(name, key);
        assertTrue(key.performClick());
    }

    @Test public void typingAndUndo() {
        tap("t"); tap("e"); tap("h"); tap("Soorsi");
        assertEquals("the ", editor.getText().toString());
        tap(ime.getString(R.string.backspace));
        assertEquals("teh", editor.getText().toString());
        tap("Soorsi");
        ime.type("ech"); tap("Soorsi"); ime.type("ned"); tap("Soorsi");
        assertEquals("the ech ned ", editor.getText().toString());
    }

    @Test public void sensitiveFields() {
        int text = InputType.TYPE_CLASS_TEXT;
        for (int variation : new int[]{InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS}) {
            info.inputType = text | variation;
            assertFalse(SoorsiService.predictionsAllowed(info));
        }
        info.inputType = text;
        info.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        ime.onStartInputView(info, true);
        assertFalse(keyboard.wantsSuggestions());
        ime.type("teh"); ime.type(" ");
        assertEquals("teh ", editor.getText().toString());
        info.inputType = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD;
        ime.onStartInputView(info, true);
        assertFalse(keyboard.wantsSuggestions());
        tap("9");
        assertEquals("teh 9", editor.getText().toString());
    }

    @Test public void personalSpellingAndCorrectionSetting() {
        Preferences prefs = new Preferences(ime);
        prefs.change("Teh", true);
        ime.onStartInputView(info, true);
        ime.type("teh"); ime.type(" ");
        prefs.change("Teh", false);
        prefs.setCorrect(false);
        ime.onStartInputView(info, true);
        ime.type("teh"); ime.type(" ");
        assertEquals("teh teh ", editor.getText().toString());
        assertEquals(Set.of(), prefs.words());
    }

    @Test public void selectionAndMidWordArePreserved() {
        ime.type("tehcat");
        editor.setSelection(3);
        ime.type(" ");
        assertEquals("teh cat", editor.getText().toString());
        editor.setSelection(3,7);
        ime.type(" ");
        assertEquals("teh ", editor.getText().toString());
    }

    @Test public void mixedTypingAndShift() {
        tap(ime.getString(R.string.shift)); tap("Ü"); tap("ö"); tap("ä");
        tap("?123"); tap("9"); tap("!"); tap("ABC"); tap("z"); tap("y");
        assertEquals("Üöä9!zy", editor.getText().toString());
    }

    @Test public void completionChecksCurrentText() throws Exception {
        var assets = ime.getAssets();
        var model = new Prediction(assets.open("words.bin"), assets.open("german.txt"),
                assets.open("english.txt"), assets.open("soorsi.txt"));
        ReflectionHelpers.setField(ime, "model", model);
        ime.type("Soo");
        shadowOf(Looper.getMainLooper()).idle();
        tap("Soorsi");
        assertEquals("Soorsi ", editor.getText().toString());
        tap(".");
        assertEquals("Soorsi.", editor.getText().toString());
        ime.type(" hüt");
        shadowOf(Looper.getMainLooper()).idle();
        editor.setSelection(0);
        ime.choose("hüt");
        assertEquals("Soorsi. hüt", editor.getText().toString());
    }

    private void render(View view, int width, int height, String name) throws IOException {
        view.measure(makeMeasureSpec(width, EXACTLY),
                height == 0 ? makeMeasureSpec(0, UNSPECIFIED) : makeMeasureSpec(height, EXACTLY));
        view.layout(0,0,width,view.getMeasuredHeight());
        Bitmap bitmap = Bitmap.createBitmap(width, view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        File folder = new File("build/previews");
        folder.mkdirs();
        try (var out = new FileOutputStream(new File(folder, name + ".png"))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));
        }
    }

    private void touch(View v, int action, float x) {
        MotionEvent event = MotionEvent.obtain(10, 10, action, x, 15, 0);
        v.dispatchTouchEvent(event);
        event.recycle();
    }

    @Test public void touchAndCancel() {
        View button = find(keyboard, "ä");
        touch(button, MotionEvent.ACTION_DOWN, 12);
        touch(button, MotionEvent.ACTION_UP, 12);
        touch(button, MotionEvent.ACTION_DOWN, 12);
        touch(button, MotionEvent.ACTION_CANCEL, 12);
        assertEquals("ä", editor.getText().toString());
    }

    @Test public void phonePreviewAndSetup() throws Exception {
        keyboard.suggest(new String[]{"Soorsi","Lozärn","Sursee"});
        render(keyboard,320,0,"phone");
        render(keyboard,780,0,"wide");
        tap("?123");
        render(keyboard,320,0,"symbols");
        tap("=<");
        render(keyboard,320,0,"more");
        info.inputType = InputType.TYPE_CLASS_NUMBER;
        ime.onStartInputView(info, true);
        render(keyboard,320,0,"number");
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            View content = activity.get().findViewById(android.R.id.content);
            render(content,360,800,"setup");
            ((EditText) content.findViewById(R.id.spelling)).setText("Soorsisch");
            find(content, ime.getString(R.string.add)).performClick();
            assertTrue(new Preferences(ime).words().contains("Soorsisch"));
        }
    }

    @Test @Config(qualifiers="de-rCH-w360dp-h750dp-night-mdpi")
    public void darkPreview() throws Exception {
        keyboard.suggest(new String[]{"Ech","Guten","Hello"});
        render(keyboard,360,0,"dark");
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            render(activity.get().findViewById(android.R.id.content),360,750,"de");
        }
    }
}
