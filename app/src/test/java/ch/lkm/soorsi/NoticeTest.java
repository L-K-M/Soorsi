package ch.lkm.soorsi;

import static android.view.View.MeasureSpec.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.text.InputType;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;

/** Short messages on the spacebar, such as the one about a word Soorsi has just learned. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=31, qualifiers="w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NoticeTest {
    private static final String NAME = "Soorsi";
    private ServiceController<SoorsiService> controller;
    private ActivityController<Activity> window;
    private SoorsiService ime;
    private Keyboard keyboard;
    private EditText editor;
    private final EditorInfo info = new EditorInfo();

    @Before public void setUp() throws Exception {
        controller = Robolectric.buildService(SoorsiService.class).create();
        ime = controller.get();
        ExecutorService loader = ReflectionHelpers.getField(ime, "loader");
        loader.submit(() -> {}).get(10, TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
        keyboard = (Keyboard) ime.onCreateInputView();
        editor = new EditText(ime);
        editor.setInputType(InputType.TYPE_CLASS_TEXT);
        ReflectionHelpers.setField(ime, "mStartedInputConnection", editor.onCreateInputConnection(info));
        ime.onStartInputView(info, false);
        // The message ends with a delayed task, which runs only while the keyboard is on screen.
        window = Robolectric.buildActivity(Activity.class).setup();
        ((FrameLayout) window.get().findViewById(android.R.id.content)).addView(keyboard);
        pass(0);
    }

    @After public void stop() {
        window.close();
        controller.destroy();
    }

    private static TextView find(View root, String title) {
        if (root instanceof TextView v && (title.equals(root.getContentDescription()) || title.contentEquals(v.getText()))) return v;
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView match = find(group.getChildAt(i), title);
                if (match != null) return match;
            }
        }
        return null;
    }

    private void tap(String title) {
        View key = find(keyboard, title);
        assertNotNull(title, key);
        assertTrue(title, key.performClick());
    }

    private TextView space() { return find(keyboard, ime.getString(R.string.space)); }
    private String label() { return space().getText().toString(); }
    private void pass(long ms) { shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS); }
    private void type(String keys) { for (char key : keys.toCharArray()) ime.type(String.valueOf(key)); }
    private void learn(String word) { type((word + " ").repeat(3)); }

    // The focus moves to another text field while the keyboard stays open.
    private void moveTo(int variation, int options) {
        ime.onFinishInputView(false);
        info.inputType = InputType.TYPE_CLASS_TEXT | variation;
        info.imeOptions = options;
        ime.onStartInputView(info, false);
    }

    private void layOut(int width) {
        keyboard.measure(makeMeasureSpec(width, EXACTLY), makeMeasureSpec(0, UNSPECIFIED));
        keyboard.layout(0, 0, width, keyboard.getMeasuredHeight());
    }

    private void render(int width, String name) throws Exception {
        layOut(width);
        Bitmap bitmap = Bitmap.createBitmap(width, keyboard.getHeight(), Bitmap.Config.ARGB_8888);
        keyboard.draw(new Canvas(bitmap));
        File folder = new File("build/previews");
        folder.mkdirs();
        try (var out = new FileOutputStream(new File(folder, name + ".png"))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out));
        }
    }

    @Test public void aLearnedWordIsMentionedOnce() {
        type("soorsitau soorsitau ");
        assertEquals(NAME, label());
        type("soorsitau ");
        assertEquals("Learned soorsitau", label());
        assertEquals(Map.of("soorsitau", 3), new Preferences(ime).learned());
        pass(2400);
        assertEquals("Learned soorsitau", label());
        pass(200);
        assertEquals(NAME, label());
        // The word is known now. Using it again is nothing new.
        type("soorsitau ");
        assertEquals(NAME, label());
        assertEquals(Map.of("soorsitau", 4), new Preferences(ime).learned());
    }

    @Test public void enterAndPunctuationMentionTheWordToo() {
        for (String end : new String[]{".", "?"}) {
            String word = end.equals(".") ? "soorsipunkt" : "soorsifrog";
            type((word + end).repeat(3));
            assertEquals("Learned " + word, label());
        }
        for (int i = 0; i < 3; i++) {
            editor.setText("");
            type("Soorsihof");
            ime.enter();
        }
        assertEquals("Learned Soorsihof", label());
    }

    @Test public void theMessageLeavesTheSuggestionsAlone() {
        learn("soorsitau");
        type("soorsit");
        pass(0);
        assertEquals("Learned soorsitau", label());
        tap("soorsitau");
        assertTrue(editor.getText().toString().endsWith("soorsitau soorsitau "));
        // The key still types a space, whatever it says.
        editor.setText("");
        assertTrue(space().performClick());
        assertEquals(" ", editor.getText().toString());
    }

    @Test public void theMessageOutlivesAChangeOfLayer() {
        type("soorsitau soorsitau soorsitau");
        tap("?123");
        tap("!");
        assertEquals("Learned soorsitau", label());
        assertTrue(space().performClick());
        assertNotNull("back on the letters", find(keyboard, "?123"));
        assertEquals("Learned soorsitau", label());
        pass(2600);
        assertEquals(NAME, label());
        // It also carries over to the next field, for example after Enter moved on to it.
        learn("soorsitag");
        moveTo(InputType.TYPE_TEXT_VARIATION_URI, 0);
        assertEquals("Learned soorsitag", label());
        pass(2600);
        assertEquals(NAME, label());
    }

    @Test public void privateFieldsEndTheMessage() {
        learn("soorsihof");
        moveTo(InputType.TYPE_TEXT_VARIATION_PASSWORD, 0);
        assertEquals(NAME, label());
        moveTo(0, 0);
        assertEquals("it does not come back", NAME, label());
        learn("soorsitau");
        assertEquals("Learned soorsitau", label());
        moveTo(0, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        assertEquals(NAME, label());
    }

    @Test public void aNewerMessageGetsItsFullTime() {
        learn("soorsitau");
        pass(2000);
        learn("soorsitag");
        pass(2000);
        assertEquals("Learned soorsitag", label());
        pass(600);
        assertEquals(NAME, label());
    }

    @Test public void someReadersGetMoreTime() {
        shadowOf(ime.getSystemService(AccessibilityManager.class)).setNonInteractiveUiTimeout(10_000);
        learn("soorsitau");
        pass(9000);
        assertEquals("Learned soorsitau", label());
        pass(1100);
        assertEquals(NAME, label());
    }

    @Test public void savingASuggestionSaysSo() {
        type("Soo");
        pass(0);
        TextView word = find(keyboard.getChildAt(0), "Soorsi");
        assertNotNull(word);
        assertTrue(word.performLongClick());
        assertTrue(new Preferences(ime).words().contains("Soorsi"));
        assertEquals("Saved Soorsi", label());
        // Android 13 and later drop toasts from a keyboard, so nothing may depend on one.
        assertEquals(0, ShadowToast.shownToastCount());
        pass(2600);
        assertEquals(NAME, label());
    }

    @Test public void fieldsWithoutLearningStaySilent() {
        for (int type : new int[]{InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_URI,
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS}) {
            moveTo(type, 0);
            learn("soorsitau");
            assertEquals(NAME, label());
        }
    }

    @Test public void talkBackReadsTheMessage() {
        AccessibilityManager manager = ime.getSystemService(AccessibilityManager.class);
        shadowOf(manager).setEnabled(true);
        learn("soorsitau");
        pass(3000);
        List<String> spoken = shadowOf(manager).getSentAccessibilityEvents().stream()
                .filter(e -> e.getEventType() == AccessibilityEvent.TYPE_ANNOUNCEMENT)
                .map(e -> e.getText().toString()).toList();
        assertEquals(List.of("[Learned soorsitau]"), spoken);
        // The key keeps its own name for a screen reader.
        assertEquals("Space", space().getContentDescription());
    }

    // What the spacebar shows of its label, with the gap an ellipsis leaves.
    private String shown() {
        Layout layout = space().getLayout();
        assertEquals("one line", 1, layout.getLineCount());
        assertTrue("inside the key", layout.getLineWidth(0) <= layout.getWidth() + 1);
        return layout.getText().toString().replace("\ufeff", "");
    }

    @Test public void messagesFitTheSpacebar() throws Exception {
        learn("Chrüsimüsi");
        for (KeyTheme theme : KeyTheme.values()) {
            keyboard.applyTheme(theme);
            render(360, "notice-" + theme.name());
            assertEquals("Learned Chrüsimüsi", shown());
        }
        render(320, "notice-320");
        assertEquals("Learned Chrüsimüsi", shown());
        render(780, "notice-780");
        assertEquals("Learned Chrüsimüsi", shown());
        // The longest word Soorsi learns loses its middle, not its ends.
        learn("Donaudampfschifffahrtskapitaenin");
        render(360, "notice-long");
        assertTrue(shown(), shown().matches("Learned Do.*….*n"));
        pass(2600);
        layOut(360);
        assertEquals(NAME, shown());
        assertEquals("the name returns to its size", 15f, space().getTextSize(), 0);
    }

    @Test @Config(qualifiers="de-rCH-w360dp-h800dp-mdpi")
    public void germanMessages() throws Exception {
        learn("Chrüsimüsi");
        assertEquals("Chrüsimüsi gelernt", label());
        render(360, "notice-de");
        assertEquals("Chrüsimüsi gelernt", shown());
        keyboard.notice(ime.getString(R.string.saved_word, "Schnäggezögli"));
        render(360, "notice-de-saved");
        assertEquals("Schnäggezögli gemerkt", label());
    }
}
