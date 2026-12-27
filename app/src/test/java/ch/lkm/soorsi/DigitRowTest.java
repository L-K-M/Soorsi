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

@RunWith(RobolectricTestRunner.class)
@Config(sdk=31, qualifiers="w360dp-h800dp-mdpi")
public class DigitRowTest {
    private static final String DIGITS = "1234567890";
    private final RecordingListener listener = new RecordingListener();
    private final Keyboard keyboard = new Keyboard(getApplication(), listener);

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

    @Test public void symbolsAndNumericViewsContainExactlyOneDigitSet() {
        for (boolean predictions : new boolean[]{true, false}) {
            keyboard.start(false, predictions, EditorInfo.IME_ACTION_DONE, false);
            tap("?123");
            assertDigitRow();
            keyboard.start(true, false, EditorInfo.IME_ACTION_DONE, false);
            assertDigitsOnce();
        }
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
        @Override public void type(String text) { typed.append(text); }
        @Override public void backspace() {}
        @Override public void enter() {}
        @Override public void choose(String word) {}
        @Override public void switchKeyboard() {}
        @Override public void moveCursor(int direction) {}
        @Override public void requestPredictions() {}
    }
}
