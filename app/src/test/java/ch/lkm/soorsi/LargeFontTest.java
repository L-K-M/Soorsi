package ch.lkm.soorsi;

import static android.view.View.MeasureSpec.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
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

/** Unusual font scales on narrow and unfolded widths. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=31, qualifiers="w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LargeFontTest {
    private ServiceController<SoorsiService> controller;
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
    }

    @After public void stop() { controller.destroy(); }

    // Robolectric has no font-scale qualifier, so apply what the system would deliver.
    private void open(float fontScale) {
        Resources r = ime.getResources();
        r.getConfiguration().fontScale = fontScale;
        r.getDisplayMetrics().scaledDensity = r.getDisplayMetrics().density * fontScale;
        keyboard = (Keyboard) ime.onCreateInputView();
        editor = new EditText(ime);
        editor.setInputType(InputType.TYPE_CLASS_TEXT);
        ReflectionHelpers.setField(ime, "mStartedInputConnection", editor.onCreateInputConnection(info));
        ime.onStartInputView(info, false);
    }

    private void render(int width, String name) throws Exception {
        keyboard.measure(makeMeasureSpec(width, EXACTLY), makeMeasureSpec(0, UNSPECIFIED));
        keyboard.layout(0, 0, width, keyboard.getMeasuredHeight());
        Bitmap bitmap = Bitmap.createBitmap(width, keyboard.getHeight(), Bitmap.Config.ARGB_8888);
        keyboard.draw(new Canvas(bitmap));
        File folder = new File("build/previews");
        folder.mkdirs();
        try (var out = new FileOutputStream(new File(folder, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private static List<TextView> keys(View root) {
        List<TextView> all = new ArrayList<>();
        if (root instanceof TextView v) all.add(v);
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) all.addAll(keys(group.getChildAt(i)));
        }
        return all;
    }

    private TextView key(String text) {
        for (TextView v : keys(keyboard)) {
            if (text.contentEquals(v.getText()) || text.contentEquals(String.valueOf(v.getContentDescription()))) return v;
        }
        throw new AssertionError("No key " + text);
    }

    private static boolean fits(TextView v) {
        return v.getLayout() != null && v.getLayout().getLineWidth(0) <= v.getLayout().getWidth() + 1;
    }

    // Single glyphs cannot wrap, so each one has to fit its key's content box by itself.
    private void assertGlyphsFit() {
        for (TextView v : keys(keyboard)) {
            String text = v.getText().toString();
            if (text.length() == 1) {
                assertTrue("'" + text + "' is " + v.getLayout().getLineWidth(0) + " px wide in "
                        + v.getLayout().getWidth() + " px", fits(v));
            }
        }
    }

    private void tap(String text) {
        assertTrue(text, key(text).performClick());
    }

    @Test public void wideLettersStayInsideNarrowKeysAtDoubleFontScale() throws Exception {
        open(2.0f);
        for (KeyTheme theme : KeyTheme.values()) {
            keyboard.applyTheme(theme);
            render(320, "font-2.0-" + theme.name() + "-320");
            assertGlyphsFit();
            assertTrue(key("m").getTextSize() < 44f);
        }
        render(780, "font-2.0-780");
        assertGlyphsFit();
        assertEquals(44f, key("m").getTextSize(), 0);
        tap(ime.getString(R.string.shift));
        render(320, "font-2.0-shift-320");
        assertGlyphsFit();
        assertEquals("W", key("W").getText().toString());
    }

    @Test public void normalFontScaleKeepsTheLetterSize() throws Exception {
        open(1.0f);
        render(320, "font-1.0-320");
        assertEquals(22f, key("m").getTextSize(), 0);
        assertGlyphsFit();
        render(780, "font-1.0-780");
        assertEquals(22f, key("w").getTextSize(), 0);
        open(1.3f);
        render(320, "font-1.3-320");
        // All letters keep one size, chosen so the widest glyph still fits a 320 dp key.
        // The bottom row now matches the other rows' width (SIDE = 1.5), so "m" is wider.
        assertEquals(25f, key("a").getTextSize(), 0);
        assertEquals(26f, key("m").getTextSize(), 0);
        assertGlyphsFit();
        render(360, "font-1.3-360");
        assertEquals(28f, key("m").getTextSize(), 0);
        assertGlyphsFit();
    }

    @Test public void wideSpacingKeepsNarrowKeysLegible() throws Exception {
        Preferences prefs = new Preferences(ime);
        prefs.setSize(Preferences.Size.LEFT, 64);
        prefs.setSize(Preferences.Size.RIGHT, 64);
        open(2.0f);
        tap(ime.getString(R.string.shift));
        keyboard.suggest(new String[]{"Eifach", "Schnäggezögli", "Lozärn"});
        render(320, "spacing-2.0-320");
        assertEquals(28, keyboard.getPaddingLeft());
        assertEquals(28, keyboard.getPaddingRight());
        assertGlyphsFit();
        assertTrue(fits(key("?123")));
        assertTrue(fits(key("Soorsi")));
        render(712, "spacing-2.0-712");
        assertEquals(64, keyboard.getPaddingLeft());
        assertEquals(64, keyboard.getPaddingRight());
    }

    @Test public void spaceBarStickersGiveWayToAWideLabel() throws Exception {
        open(1.0f);
        render(320, "stickers-1.0-320");
        TextView space = key("Soorsi");
        int label = Math.round(space.getPaint().measureText("Soorsi"));
        assertTrue("the default label leaves room for the stickers",
                KeyArt.roomForStickers(space.getWidth(), label, 1f));
        open(1.3f);
        render(320, "stickers-1.3-320");
        space = key("Soorsi");
        label = Math.round(space.getPaint().measureText("Soorsi"));
        assertTrue("1.3 still leaves a gap", KeyArt.roomForStickers(space.getWidth(), label, 1f));
        open(2.0f);
        render(320, "stickers-2.0-320");
        space = key("Soorsi");
        label = Math.round(space.getPaint().measureText("Soorsi"));
        assertFalse("the label fills the key, so the cap stays plain",
                KeyArt.roomForStickers(space.getWidth(), label, 1f));
        render(780, "stickers-2.0-780");
    }

    @Test public void suggestionsStayReadableAndEllipsizeInTheMiddle() throws Exception {
        open(2.0f);
        keyboard.suggest(new String[]{"Eifach", "Schnäggezögli", "Lozärn"});
        render(320, "font-2.0-suggestions-320");
        TextView longWord = key("Schnäggezögli");
        assertEquals(TextUtils.TruncateAt.MIDDLE, longWord.getEllipsize());
        // 11 sp at 2.0 is 22 px: the floor, below which a word is cut in the middle instead.
        assertEquals(22f, longWord.getTextSize(), .01f);
        assertTrue(longWord.getLayout().getEllipsisCount(0) > 0);
        assertEquals(24f, key("Eifach").getTextSize(), .01f);
        assertTrue(fits(key("Eifach")));
        assertEquals(22f, key("Lozärn").getTextSize(), .01f);
        assertEquals(0, key("Lozärn").getLayout().getEllipsisCount(0));
        // The whole word is still what TalkBack reads and what a tap commits.
        assertEquals("Schnäggezögli", longWord.getText().toString());
        assertEquals("Schnäggezögli", String.valueOf(longWord.createAccessibilityNodeInfo().getText()));
        render(780, "font-2.0-suggestions-780");
        assertEquals(32f, key("Schnäggezögli").getTextSize(), .01f);
        assertEquals(0, key("Schnäggezögli").getLayout().getEllipsisCount(0));
    }

    @Test public void symbolLayersAlsoFit() throws Exception {
        open(2.0f);
        tap("?123");
        render(320, "font-2.0-symbols-320");
        assertGlyphsFit();
        tap("=<");
        render(320, "font-2.0-more-320");
        assertGlyphsFit();
        tap("123");
        render(780, "font-2.0-symbols-780");
        assertGlyphsFit();
        info.inputType = InputType.TYPE_CLASS_NUMBER;
        ime.onStartInputView(info, true);
        render(320, "font-2.0-number-320");
        assertGlyphsFit();
    }

    @Test @Config(qualifiers="de-rCH-w320dp-h650dp-mdpi")
    public void germanNarrowAtOnePointThree() throws Exception {
        open(1.3f);
        render(320, "font-1.3-de-320");
        assertGlyphsFit();
        keyboard.suggest(new String[]{"Eifach", "Schriibwis", "Lozärn"});
        render(320, "font-1.3-de-suggestions-320");
        for (String word : new String[]{"Eifach", "Schriibwis", "Lozärn"}) assertTrue(word, fits(key(word)));
    }
}
