package ch.lkm.soorsi;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.text.InputType;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.EditText;
import android.widget.TextView;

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

/**
 * Every query here is a round trip into the app that owns the text field. The keyboard runs on
 * the thread that has to answer the next keystroke, so the counts are part of its response time.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=31, qualifiers="w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class EditorReadTest {
    private ServiceController<SoorsiService> controller;
    private SoorsiService ime;
    private Keyboard keyboard;
    private EditText editor;
    private EditorInfo info;
    private Counting connection;

    /** Counts the text queries one keystroke makes. */
    private static final class Counting extends InputConnectionWrapper {
        int before, after, selected, caps;

        Counting(InputConnection target) { super(target, true); }

        @Override public CharSequence getTextBeforeCursor(int n, int flags) {
            before++;
            return super.getTextBeforeCursor(n, flags);
        }

        @Override public CharSequence getTextAfterCursor(int n, int flags) {
            after++;
            return super.getTextAfterCursor(n, flags);
        }

        @Override public CharSequence getSelectedText(int flags) {
            selected++;
            return super.getSelectedText(flags);
        }

        @Override public int getCursorCapsMode(int modes) {
            caps++;
            return super.getCursorCapsMode(modes);
        }

        int total() { return before + after + selected + caps; }

        void reset() { before = after = selected = caps = 0; }

        @Override public String toString() {
            return "before=" + before + " after=" + after + " selected=" + selected + " caps=" + caps;
        }
    }

    @Before public void setUp() throws Exception {
        controller = Robolectric.buildService(SoorsiService.class).create();
        ime = controller.get();
        ExecutorService loader = ReflectionHelpers.getField(ime, "loader");
        loader.submit(() -> {}).get(10, TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
        keyboard = (Keyboard) ime.onCreateInputView();
        editor = new EditText(ime);
        editor.setInputType(InputType.TYPE_CLASS_TEXT);
        info = new EditorInfo();
        connection = new Counting(editor.onCreateInputConnection(info));
        ReflectionHelpers.setField(ime, "mStartedInputConnection", connection);
        ime.onStartInputView(info, false);
        shadowOf(Looper.getMainLooper()).idle();
        connection.reset();
    }

    @After public void stop() { controller.destroy(); }

    private void settle() { shadowOf(Looper.getMainLooper()).idle(); }

    private View find(View root, String name) {
        if (name.equals(root.getContentDescription())) return root;
        if (root instanceof TextView text && name.contentEquals(text.getText())) return root;
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = find(group.getChildAt(i), name);
                if (match != null) return match;
            }
        }
        return null;
    }

    private void touch(View key, int action, float x) {
        MotionEvent event = MotionEvent.obtain(10, 10, action, x, 15, 0);
        key.dispatchTouchEvent(event);
        event.recycle();
    }

    @Test public void choosingASuggestionReplacesTheWholeAccentedWord() {
        editor.setText("im cafe\u0301");
        editor.setSelection(editor.length());
        ime.requestPredictions();
        settle();
        ime.choose("Caféhaus");
        assertEquals("im Caféhaus ", editor.getText().toString());
    }

    @Test public void editingInsideAWordIncludesItsMarksAndSupplementaryLetters() {
        for (String rest : new String[] {"\u0301", "\u0301s", "\uD801\uDC00", "s"}) {
            editor.setText("cafe" + rest + "!");
            editor.setSelection(4);
            ime.requestPredictions();
            settle();
            ime.choose("Kaffee");
            assertEquals("Kaffee!", editor.getText().toString());
        }
    }

    @Test public void selectingAnAccentedWordKeepsThePrecedingEmoji() {
        editor.setText("☕\uFE0Fcafe\u0301!");
        editor.setSelection(2, editor.length() - 1);
        ime.requestPredictions();
        settle();
        ime.choose("Kaffee");
        assertEquals("☕\uFE0FKaffee!", editor.getText().toString());
    }

    @Test public void backspaceSkipsLearningQueriesWithNoPendingWords() {
        ime.type("a");
        settle();
        connection.reset();
        ime.backspace();
        assertEquals(0, connection.total());
    }

    @Test public void aLetterChecksEachSideAndSelectionOnce() {
        connection.reset();
        ime.type("a");
        settle();
        System.out.println("letter: " + connection);
        assertOneBoundaryRead();
    }

    private void assertOneBoundaryRead() {
        assertEquals(1, connection.before);
        assertEquals(1, connection.selected);
        assertEquals(1, connection.after);
        assertEquals(0, connection.caps);
    }

    @Test public void correctionRevalidatesBeforeDeletingAndReusesTheResult() {
        ime.type("vool");
        settle();
        connection.reset();
        ime.type("!");
        settle();
        System.out.println("punctuation with correction: " + connection);
        assertEquals("cool! ", editor.getText().toString());
        assertEquals(2, connection.before);
        assertEquals(1, connection.selected);
        assertEquals(1, connection.after);
        assertEquals(4, connection.total());
    }

    @Test public void aPlainSpaceDoesNotAskForTheSameTextTwice() {
        ime.type("Hoi");
        settle();
        connection.reset();
        ime.type(" ");
        settle();
        System.out.println("plain space: " + connection);
        assertEquals("Hoi ", editor.getText().toString());
        assertOneBoundaryRead();
    }

    @Test public void accessibleMoveRefreshesWithoutWaitingForTouchRelease() {
        ime.type("Hoi");
        settle();
        editor.setSelection(1);
        View space = find(keyboard, ime.getString(R.string.space));
        assertTrue(space.performAccessibilityAction(R.id.cursor_right, null));
        assertEquals(Boolean.FALSE, ReflectionHelpers.getField(ime, "movingCursor"));
        connection.reset();
        settle();
        assertOneBoundaryRead();
    }

    @Test public void spaceDragChecksEdgesButDefersCapitalizationAndPredictions() {
        // Sentence capitalisation is the common chat case, and the one that asks for the caps mode.
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        ime.onStartInputView(info, true);
        ime.type("Hoi zäme");
        settle();
        View space = find(keyboard, ime.getString(R.string.space));
        assertNotNull(space);
        connection.reset();
        touch(space, MotionEvent.ACTION_DOWN, 100);
        for (int step = 1; step <= 4; step++) touch(space, MotionEvent.ACTION_MOVE, 100 + 20 * step);
        System.out.println("drag steps: " + connection);
        assertEquals(0, connection.caps);
        assertTrue(connection.selected > 0);
        connection.reset();
        touch(space, MotionEvent.ACTION_UP, 180);
        settle();
        System.out.println("after the drag: " + connection);
        assertEquals(1, connection.caps);
        assertEquals(1, connection.before);
        assertEquals(1, connection.after);
        assertEquals(1, connection.selected);
    }

    // On a phone the editor reports the selection after the keyboard's own refresh
    // already ran, so every keystroke asked for the same text twice. The repeated
    // update re-reads the context once to see that nothing changed.
    @Test public void theSelectionUpdateAfterAKeystrokeDoesNotRepeatTheWork() {
        int cursor = 0;
        for (char c : "Soo".toCharArray()) {
            connection.reset();
            ime.type(String.valueOf(c));
            settle();
            assertOneBoundaryRead();
            ime.onUpdateSelection(cursor, cursor, ++cursor, cursor, -1, -1);
            settle();
            assertEquals(2, connection.before);
            assertEquals(1, connection.selected);
            assertEquals(1, connection.after);
        }
    }

    // A skipped duplicate must not hide a real change: the cursor jumps into the
    // word, so the next update still reads and recomputes the strip.
    @Test public void aCursorJumpStillRefreshesAfterASkippedUpdate() {
        int cursor = 0;
        for (char c : "Hoi".toCharArray()) {
            ime.type(String.valueOf(c));
            settle();
            ime.onUpdateSelection(cursor, cursor, ++cursor, cursor, -1, -1);
            settle();
        }
        connection.reset();
        ime.onUpdateSelection(cursor, cursor, 1, 1, -1, -1);
        settle();
        assertOneBoundaryRead();
    }
}
