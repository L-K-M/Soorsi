package ch.lkm.soorsi;

import static org.junit.Assert.*;
import static org.robolectric.RuntimeEnvironment.getApplication;

import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=31, qualifiers="w360dp-h800dp-mdpi")
public class DigitRowTest {
    private static final String DIGITS = "1234567890";
    private final RecordingListener listener = new RecordingListener();
    private final Keyboard keyboard = new Keyboard(getApplication(), listener,
            new Clips(getApplication(), new Preferences(getApplication()), () -> {}, () -> {}));

    @Test public void digitRowIsPermanentAcrossLayersAndPredictionModes() {
        for (boolean predictions : new boolean[]{true, false}) {
            keyboard.start(false, predictions, EditorInfo.IME_ACTION_DONE, false);
            assertDigitRow();
            assertEquals("q", texts(keyboard.getChildAt(2)).get(0));
            tap("?123");
            assertDigitRow();
            tap("=<");
            assertDigitRow();
            tap("ABC");
            assertDigitRow();
            assertEquals("q", texts(keyboard.getChildAt(2)).get(0));
        }
    }

    @Test public void shiftedLettersKeepNumericRowAndCallbacks() {
        keyboard.start(false, true, EditorInfo.IME_ACTION_DONE, false);
        tap("Shift");
        assertTrue(keyboard.uppercase());
        assertEquals("Q", texts(keyboard.getChildAt(2)).get(0));
        assertDigitRow();
        for (char digit : DIGITS.toCharArray()) tap(String.valueOf(digit));
        assertEquals(DIGITS, listener.typed.toString());
    }

    @Test public void numberPadOffersTheKeyboardSwitcher() {
        keyboard.start(true, false, EditorInfo.IME_ACTION_DONE, false);
        assertDigitsOnce();
        View globe = find(keyboard, keyboard.getContext().getString(R.string.choose));
        assertNotNull(globe);
        assertTrue(globe.performClick());
        assertEquals(1, listener.pickerRequests);
        tap("0");
        assertEquals("0", listener.typed.toString());
    }

    @Test public void numberPadPunctuationUsesControlStyling() {
        keyboard.start(true, false, EditorInfo.IME_ACTION_DONE, false);
        for (String digit : new String[]{"1", "5", "0"}) {
            assertEquals(digit, KeyArt.Face.LETTER, ReflectionHelpers.getField(find(keyboard, digit), "face"));
        }
        for (String mark : new String[]{"+", "*", "-", "#", ",", "/", ".", ":"}) {
            assertEquals(mark, KeyArt.Face.CONTROL, ReflectionHelpers.getField(find(keyboard, mark), "face"));
        }
    }

    @Test public void symbolsAndNumericViewsContainExactlyOneDigitSet() {
        for (boolean predictions : new boolean[]{true, false}) {
            keyboard.start(false, predictions, EditorInfo.IME_ACTION_DONE, false);
            tap("?123");
            assertDigitRow();
            keyboard.start(true, false, EditorInfo.IME_ACTION_DONE, false);
            assertDigitsOnce();
        }
    }

    @Test public void heightSettingScalesShownAndFutureLetterAndNumberLayouts() {
        for (boolean numbers : new boolean[]{false, true}) {
            if (numbers) keyboard.applyHeight(100);
            keyboard.start(numbers, false, EditorInfo.IME_ACTION_DONE, false);
            int defaultHeight = height();
            keyboard.applyHeight(80);
            assertTrue(height() < defaultHeight);
            keyboard.applyHeight(100);
            assertEquals(defaultHeight, height());
            keyboard.applyHeight(130);
            assertTrue(height() > defaultHeight);
            assertDigitsOnce();
        }
    }

    @Test public void heightChangesPreserveShiftedLetters() {
        keyboard.start(false, true, EditorInfo.IME_ACTION_DONE, false);
        int defaultHeight = height();
        tap("Shift");
        keyboard.applyHeight(80);
        assertTrue(height() < defaultHeight);
        assertTrue(keyboard.uppercase());
        assertEquals("Q", texts(keyboard.getChildAt(2)).get(0));
        assertDigitRow();
    }

    @Test public void heightChangesPreserveSymbolsAcrossLayerSwitches() {
        keyboard.start(false, false, EditorInfo.IME_ACTION_DONE, false);
        int defaultHeight = height();
        tap("?123");
        keyboard.applyHeight(80);
        assertTrue(height() < defaultHeight);
        assertNotNull(find(keyboard, "=<"));
        assertDigitRow();
        int symbolsHeight = height();
        tap("ABC");
        assertEquals(symbolsHeight, height());
        assertNotNull(find(keyboard, "?123"));
        assertDigitRow();
        tap("?123");
        assertEquals(symbolsHeight, height());
        assertNotNull(find(keyboard, "=<"));
        assertDigitRow();
    }

    private int height() {
        keyboard.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        return keyboard.getMeasuredHeight();
    }

    private void assertDigitRow() {
        assertEquals(DIGITS, String.join("", texts(keyboard.getChildAt(1))));
        assertDigitsOnce();
    }

    private void assertDigitsOnce() {
        assertEquals("0123456789", String.join("", texts(keyboard).stream()
                .filter(text -> text.matches("[0-9]")).sorted().toList()));
    }

    private static List<String> texts(View view) {
        List<String> result = new ArrayList<>();
        if (view instanceof TextView text) result.add(text.getText().toString());
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) result.addAll(texts(group.getChildAt(i)));
        }
        return result;
    }

    private void tap(String text) {
        View key = find(keyboard, text);
        assertNotNull(text, key);
        assertTrue(key.performClick());
    }

    private static View find(View root, String text) {
        if (text.equals(root.getContentDescription())) return root;
        if (root instanceof TextView view && text.contentEquals(view.getText())) return root;
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = find(group.getChildAt(i), text);
                if (match != null) return match;
            }
        }
        return null;
    }

    private static final class RecordingListener implements Keyboard.Listener {
        final StringBuilder typed = new StringBuilder();
        int pickerRequests;
        @Override public void type(String text) { typed.append(text); }
        @Override public void backspace() {}
        @Override public void deleteWord() {}
        @Override public void enter() {}
        @Override public void choose(String word) {}
        @Override public void switchKeyboard() { pickerRequests++; }
        @Override public void saveWord(String word) {}
        @Override public void cursorSettled() {}
        @Override public void arrow(int code, boolean select) {}
        @Override public void requestPredictions() {}
        @Override public void doubleSpace() {}
        @Override public void edit(Keyboard.Edit action) {}
        @Override public void paste(String text) {}
    }
}
