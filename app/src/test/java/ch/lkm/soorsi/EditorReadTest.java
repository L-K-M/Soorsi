package ch.lkm.soorsi;

import static org.junit.Assert.*;
import static android.view.View.MeasureSpec.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.EditText;
import android.widget.TextView;

import java.time.Duration;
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

    // Applies Delete to the unattached editor and reports the selection afterwards, as a
    // field does on a phone.
    private void deletionsReachTheEditor() {
        Handler main = new Handler(Looper.getMainLooper());
        ReflectionHelpers.setField(ime, "mStartedInputConnection", new InputConnectionWrapper(connection, true) {
            int cursor = editor.length();

            @Override public boolean sendKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getKeyCode() == KeyEvent.KEYCODE_DEL) {
                    Editable text = editor.getEditableText();
                    if (text.length() > 0) text.delete(text.length() - 1, text.length());
                    int[] at = {cursor, cursor, text.length()};
                    cursor = text.length();
                    main.post(() -> ime.onUpdateSelection(at[0], at[1], at[2], at[2], -1, -1));
                    return true;
                }
                return super.sendKeyEvent(event);
            }
        });
    }

    // The repeating delete reschedules itself, so the clock must move in small steps.
    private void hold(long totalMs) {
        for (int tick = 0; tick * 25 < totalMs; tick++) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(25));
    }

    private void touchAt(View key, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(10, 10, action, x, y, 0);
        key.dispatchTouchEvent(event);
        event.recycle();
    }

    private View eraseKey() {
        View erase = find(keyboard, ime.getString(R.string.backspace));
        erase.measure(makeMeasureSpec(360, EXACTLY), makeMeasureSpec(0, UNSPECIFIED));
        erase.layout(0, 0, 360, erase.getMeasuredHeight());
        return erase;
    }

    private String strip() {
        ViewGroup bar = (ViewGroup) keyboard.getChildAt(0);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < bar.getChildCount(); i++) text.append(((TextView) bar.getChildAt(i)).getText());
        return text.toString();
    }

    // A real tap: down and up in the middle of the key.
    private void tapKey(View key) {
        float x = key.getWidth() / 2f, y = key.getHeight() / 2f;
        touchAt(key, MotionEvent.ACTION_DOWN, x, y);
        touchAt(key, MotionEvent.ACTION_UP, x, y);
    }

    private View shiftKey() { return find(keyboard, ime.getString(R.string.shift)); }

    // A letter key whatever its case, so a test can type after a gesture whose Shift state is in question.
    private View letterKey(char c) {
        for (int row = 2; row <= 4; row++) {
            View key = find(keyboard.getChildAt(row), String.valueOf(c));
            if (key == null) key = find(keyboard.getChildAt(row), String.valueOf(Character.toUpperCase(c)));
            if (key != null) return key;
        }
        throw new AssertionError("Missing letter " + c);
    }

    // The keyboard in its window, laid out as on a 360 dp phone.
    private void layOutKeyboard() {
        keyboard.measure(makeMeasureSpec(360, EXACTLY), makeMeasureSpec(0, UNSPECIFIED));
        keyboard.layout(0, 0, 360, keyboard.getMeasuredHeight());
    }

    // Held Backspace repeats from 64 ms down to 28 ms. Before each deletion asked the editor
    // five times, about 175 synchronous questions a second on the thread that also has to draw
    // the next frame.
    @Test public void aHeldBackspaceAsksTheEditorOnceItIsReleased() {
        // Sentence capitalisation is the common chat case, and the one that asks for the caps mode.
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        ime.onStartInputView(info, true);
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            layOutKeyboard();
            ime.type("Hoi zäme");
            settle();
            deletionsReachTheEditor();
            View erase = eraseKey();
            connection.reset();
            touchAt(erase, MotionEvent.ACTION_DOWN, 10, 15);
            // 380 ms pass before the first deletion. It asks as a tap does: the caps mode
            // twice, once before its selection update and once with it, and the text once.
            hold(420);
            assertEquals("Hoi zäm", editor.getText().toString());
            assertEquals(connection.toString(), 5, connection.total());
            String shown = strip();
            connection.reset();
            // While the key repeats, only Delete goes out and the strip keeps what it showed.
            hold(280);
            int deleted = 8 - editor.length();
            assertTrue("the hold deleted " + deleted + " characters", deleted >= 5);
            assertEquals(connection.toString(), 0, connection.total());
            assertEquals(shown, strip());
            touchAt(erase, MotionEvent.ACTION_UP, 10, 15);
            // The release brought one round of questions, and with it the strip for what is left.
            settle();
            assertEquals(connection.toString(), 4, connection.total());
            assertEquals(1, connection.before);
            assertEquals(1, connection.selected);
            assertEquals(1, connection.after);
            assertEquals(1, connection.caps);
            assertNotEquals(shown, strip());
        }
    }

    @Test public void aLetterTappedRightAfterAHeldDeletionGetsTheSentenceCapital() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        ime.onStartInputView(info, true);
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            layOutKeyboard();
            // A small letter in the second word, because an editor keeps capitals on after a
            // single capital one, as in "J. K. Rowling".
            ime.type("Hoi. zä");
            // The editor's update after the last letter, which takes the capitals back down.
            ime.onUpdateSelection(7, 7, 7, 7, -1, -1);
            settle();
            assertFalse(keyboard.uppercase());
            deletionsReachTheEditor();
            View erase = eraseKey();
            View letter = letterKey('z');
            // 380 ms pass before the first deletion; the second follows 64 ms later.
            touchAt(erase, MotionEvent.ACTION_DOWN, 10, 15);
            hold(490);
            assertEquals("Hoi. ", editor.getText().toString());
            touchAt(erase, MotionEvent.ACTION_UP, 10, 15);
            // The capitals are on as soon as the key is released. A letter tapped at once, with
            // no wait for a delayed round, takes them.
            assertTrue(keyboard.uppercase());
            tapKey(letter);
            assertEquals("Hoi. Z", editor.getText().toString());
            assertFalse(keyboard.uppercase());
        }
    }

    @Test public void aShiftTapRightAfterAHeldDeletionStaysOn() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            layOutKeyboard();
            ime.type("Hoi zäme");
            settle();
            deletionsReachTheEditor();
            View erase = eraseKey();
            View letter = letterKey('z');
            touchAt(erase, MotionEvent.ACTION_DOWN, 10, 15);
            hold(490);
            assertEquals("Hoi zä", editor.getText().toString());
            // The hold ends inside a lower-case sentence, and Shift is tapped at once.
            touchAt(erase, MotionEvent.ACTION_UP, 10, 15);
            tapKey(shiftKey());
            assertTrue(keyboard.uppercase());
            // Whatever the hold still had to do comes and goes without undoing that tap.
            hold(150);
            assertTrue(keyboard.uppercase());
            tapKey(letter);
            assertEquals("Hoi zäZ", editor.getText().toString());
            assertFalse(keyboard.uppercase());
        }
    }

    @Test public void aLateRoundAfterAFingerSlidesOffKeepsShiftAndItsDoubleClick() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            layOutKeyboard();
            ime.type("Hoi zäme");
            settle();
            deletionsReachTheEditor();
            View erase = eraseKey();
            View letter = letterKey('z');
            // The finger leaves the key, so there is no release and the timeout round follows later.
            touchAt(erase, MotionEvent.ACTION_DOWN, 10, 15);
            hold(490);
            assertEquals("Hoi zä", editor.getText().toString());
            touchAt(erase, MotionEvent.ACTION_MOVE, 10, -100);
            tapKey(shiftKey());
            assertTrue(keyboard.uppercase());
            hold(150);
            assertTrue(keyboard.uppercase());
            tapKey(letter);
            assertEquals("Hoi zäZ", editor.getText().toString());
            touchAt(erase, MotionEvent.ACTION_UP, 10, -100);
            // A double tap on Shift for Caps Lock is not forgotten either.
            touchAt(erase, MotionEvent.ACTION_DOWN, 10, 15);
            hold(490);
            assertEquals("Hoi z", editor.getText().toString());
            touchAt(erase, MotionEvent.ACTION_MOVE, 10, -100);
            tapKey(shiftKey());
            tapKey(shiftKey());
            assertTrue(keyboard.uppercase());
            hold(150);
            assertTrue(keyboard.uppercase());
            tapKey(letter);
            assertEquals("Hoi zZ", editor.getText().toString());
            // Caps Lock stays on after the letter.
            assertTrue(keyboard.uppercase());
            touchAt(erase, MotionEvent.ACTION_UP, 10, -100);
        }
    }

    @Test public void anotherKeyDuringAHeldDeletionGetsTheCurrentCapitalisation() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        ime.onStartInputView(info, true);
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            layOutKeyboard();
            ime.type("Hoi. zä");
            ime.onUpdateSelection(7, 7, 7, 7, -1, -1);
            settle();
            assertFalse(keyboard.uppercase());
            deletionsReachTheEditor();
            View erase = eraseKey();
            View letter = letterKey('z');
            touchAt(erase, MotionEvent.ACTION_DOWN, 10, 15);
            hold(490);
            assertEquals("Hoi. ", editor.getText().toString());
            // Still holding Backspace, with the finger off the key, another finger types.
            touchAt(erase, MotionEvent.ACTION_MOVE, 10, -100);
            tapKey(letter);
            assertEquals("Hoi. Z", editor.getText().toString());
            touchAt(erase, MotionEvent.ACTION_UP, 10, -100);
        }
    }

    @Test public void aFieldRestartCancelsTheRoundAHeldDeletionLeftPending() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            layOutKeyboard();
            // A field with an id restarts into the same keys, without a new gesture.
            info.fieldId = 77;
            ime.onStartInputView(info, false);
            ime.type("Hoi zäme");
            settle();
            deletionsReachTheEditor();
            ime.onStartInputView(info, false);
            settle();
            View erase = eraseKey();
            touchAt(erase, MotionEvent.ACTION_DOWN, 10, 15);
            hold(490);
            assertEquals("Hoi zä", editor.getText().toString());
            // The finger leaves the key before the pending round has run, so no release reports it.
            touchAt(erase, MotionEvent.ACTION_MOVE, 10, -100);
            // The app restarts the same field. It reads the context once for itself; this field
            // has no capitals.
            connection.reset();
            ime.onStartInputView(info, true);
            settle();
            assertEquals(connection.toString(), 3, connection.total());
            // The round from before the restart never arrives, not with the timeout and not later.
            hold(150);
            assertEquals(connection.toString(), 3, connection.total());
            touchAt(erase, MotionEvent.ACTION_UP, 10, -100);
            hold(150);
            assertEquals(connection.toString(), 3, connection.total());
            assertEquals("Hoi zä", editor.getText().toString());
        }
    }

    @Test public void aPauseInAHeldDeletionRefreshesAndTheNextDeletionAsksAgain() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            layOutKeyboard();
            ime.type("abcdefgh");
            settle();
            deletionsReachTheEditor();
            View erase = eraseKey();
            connection.reset();
            touchAt(erase, MotionEvent.ACTION_DOWN, 10, 15);
            hold(500);
            assertEquals("abcdef", editor.getText().toString());
            // Sliding off stops the repeat. The pause brings its refresh: this field has no
            // capitalisation to ask for, so that is the three text queries.
            assertEquals(connection.toString(), 3, connection.total());
            connection.reset();
            touchAt(erase, MotionEvent.ACTION_MOVE, 10, -100);
            hold(150);
            assertEquals(connection.toString(), 3, connection.total());
            // Coming back restarts the repeat. More than 100 ms passed, so that deletion is
            // handled like a tap and the following ones wait again.
            connection.reset();
            touchAt(erase, MotionEvent.ACTION_MOVE, 10, 15);
            hold(70);
            assertEquals("abcde", editor.getText().toString());
            assertEquals(connection.toString(), 3, connection.total());
            connection.reset();
            hold(60);
            assertEquals("abcd", editor.getText().toString());
            assertEquals(connection.toString(), 0, connection.total());
            touchAt(erase, MotionEvent.ACTION_UP, 10, 15);
        }
    }

    // Both gestures finish work when a key is released, so they must not undo each other.
    @Test public void aShiftSlideRightAfterAHeldDeletionTypesOneCapital() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            layOutKeyboard();
            ime.type("hoi zäme zäme");
            settle();
            deletionsReachTheEditor();
            View erase = eraseKey(), shift = shiftKey(), y = letterKey('y');
            float to = (y.getLeft() + y.getRight()) / 2f - shift.getLeft();
            touchAt(erase, MotionEvent.ACTION_DOWN, 10, 15); hold(490); touchAt(erase, MotionEvent.ACTION_UP, 10, 15);
            String left = editor.getText().toString();
            touchAt(shift, MotionEvent.ACTION_DOWN, 12, 15); touchAt(shift, MotionEvent.ACTION_MOVE, to, 15); touchAt(shift, MotionEvent.ACTION_UP, to, 15);
            assertEquals(left + "Y", editor.getText().toString());
            hold(150); settle();
            assertFalse(keyboard.uppercase());
            tapKey(letterKey('z'));
            assertEquals(left + "Yz", editor.getText().toString());
            // Same, but the slide is cancelled.
            touchAt(erase, MotionEvent.ACTION_DOWN, 10, 15); hold(490); touchAt(erase, MotionEvent.ACTION_UP, 10, 15);
            left = editor.getText().toString();
            touchAt(shift, MotionEvent.ACTION_DOWN, 12, 15); touchAt(shift, MotionEvent.ACTION_MOVE, to, 15); touchAt(shift, MotionEvent.ACTION_CANCEL, to, 15);
            hold(150); settle();
            assertFalse(keyboard.uppercase());
            tapKey(letterKey('z'));
            assertEquals(left + "z", editor.getText().toString());
            // Backspace is still held when the other thumb slides from Shift.
            touchAt(erase, MotionEvent.ACTION_DOWN, 10, 15); hold(490);
            touchAt(shift, MotionEvent.ACTION_DOWN, 12, 15); touchAt(shift, MotionEvent.ACTION_MOVE, to, 15); touchAt(shift, MotionEvent.ACTION_UP, to, 15);
            left = editor.getText().toString();
            assertTrue(left, left.endsWith("Y"));
            hold(300); touchAt(erase, MotionEvent.ACTION_UP, 10, 15); settle();
            assertEquals(left, editor.getText().toString());
            assertFalse(keyboard.uppercase());
            assertFalse((boolean) ReflectionHelpers.getField(ime, "settling"));
        }
    }
}
