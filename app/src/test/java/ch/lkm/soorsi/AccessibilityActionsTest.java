package ch.lkm.soorsi;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;
import android.widget.TextView;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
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
import org.robolectric.util.ReflectionHelpers;

/** TalkBack, Switch Access and D-pad users activate keys without touch gestures. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=31, qualifiers="w360dp-h800dp-mdpi")
public class AccessibilityActionsTest {
    private ServiceController<SoorsiService> controller;
    private SoorsiService ime;
    private Keyboard keyboard;
    private EditText editor;
    private final EditorInfo info = new EditorInfo();
    private Recording connection;

    // Robolectric drops key events sent to an unattached editor, so count them and apply
    // what the editor would do for Delete. Context reads are counted the same way.
    private static final class Recording implements InvocationHandler {
        final InputConnection real;
        final EditText editor;
        int deletes, reads, maxAfter;

        Recording(InputConnection real, EditText editor) {
            this.real = real;
            this.editor = editor;
        }

        InputConnection proxy() {
            return (InputConnection) Proxy.newProxyInstance(InputConnection.class.getClassLoader(),
                    new Class<?>[]{InputConnection.class}, this);
        }

        @Override public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if (name.equals("getTextBeforeCursor") || name.equals("getTextAfterCursor")
                    || name.equals("getSelectedText") || name.equals("getCursorCapsMode")) reads++;
            if (name.equals("getTextAfterCursor")) maxAfter = Math.max(maxAfter, (Integer) args[0]);
            if (name.equals("sendKeyEvent") && ((KeyEvent) args[0]).getKeyCode() == KeyEvent.KEYCODE_DEL
                    && ((KeyEvent) args[0]).getAction() == KeyEvent.ACTION_DOWN) {
                deletes++;
                Editable text = editor.getText();
                int a = Math.min(editor.getSelectionStart(), editor.getSelectionEnd());
                int b = Math.max(editor.getSelectionStart(), editor.getSelectionEnd());
                text.delete(a == b && a > 0 ? a - 1 : a, b);
            }
            try {
                return method.invoke(real, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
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
        connection = new Recording(editor.onCreateInputConnection(info), editor);
        ReflectionHelpers.setField(ime, "mStartedInputConnection", connection.proxy());
        ime.onStartInputView(info, false);
    }

    @After public void stop() { controller.destroy(); }

    private void start(int inputType, int imeOptions) {
        info.inputType = inputType;
        info.imeOptions = imeOptions;
        ime.onStartInputView(info, true);
    }

    private static View find(View root, String title) {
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

    private static List<Integer> ids(View key) {
        List<Integer> ids = new ArrayList<>();
        for (var action : key.createAccessibilityNodeInfo().getActionList()) ids.add(action.getId());
        return ids;
    }

    private static String label(View key, int id) {
        for (var action : key.createAccessibilityNodeInfo().getActionList()) {
            if (action.getId() == id) return String.valueOf(action.getLabel());
        }
        return null;
    }

    private static List<Integer> appActions(View key) {
        List<Integer> own = new ArrayList<>();
        for (int id : ids(key)) if (id >= 0x7f000000) own.add(id);
        return own;
    }

    private View key(String name) {
        View key = find(keyboard, name);
        assertNotNull(name, key);
        return key;
    }

    private void perform(String name, int action) {
        assertTrue(name, key(name).performAccessibilityAction(action, null));
    }

    private void deleteWord() { perform(ime.getString(R.string.backspace), R.id.delete_word); }

    @Test public void backspaceDeletesThePreviousWordInOneStep() {
        View backspace = key(ime.getString(R.string.backspace));
        assertEquals(ime.getString(R.string.delete_word), label(backspace, R.id.delete_word));
        assertEquals(List.of(R.id.delete_word), appActions(backspace));
        ime.type("Ech bi grad z Lozärn ");
        connection.reads = 0;
        deleteWord();
        // One look for a selection, one bounded window before the cursor, and one
        // bounded window after it. The after read lets undo reject a moved or changed cursor.
        assertEquals(3, connection.reads);
        assertEquals(0, connection.deletes);
        assertEquals("Ech bi grad z ", editor.getText().toString());
        deleteWord();
        deleteWord();
        assertEquals("Ech bi ", editor.getText().toString());
    }

    @Test public void wordDeletionStopsAtWhitespaceAndKeepsTheFollowingText() {
        editor.setText("Lozärn! hüt");
        editor.setSelection(6);
        deleteWord();
        assertEquals("! hüt", editor.getText().toString());
        editor.setText("ech ha\n");
        editor.setSelection(7);
        deleteWord();
        assertEquals("ech ", editor.getText().toString());
        editor.setText("ech  two  ");
        editor.setSelection(10);
        deleteWord();
        assertEquals("ech  ", editor.getText().toString());
        editor.setText("  ");
        editor.setSelection(2);
        deleteWord();
        assertEquals("", editor.getText().toString());
        editor.setText("");
        deleteWord();
        assertEquals("", editor.getText().toString());
        editor.setText("Lozärn");
        editor.setSelection(0);
        deleteWord();
        assertEquals("Lozärn", editor.getText().toString());
    }

    @Test public void wordDeletionReplacesTheCorrectionUndo() {
        typeKeys("vool ");
        assertEquals("cool ", editor.getText().toString());
        deleteWord();
        assertEquals("", editor.getText().toString());
        key(ime.getString(R.string.backspace)).performClick();
        assertEquals("cool ", editor.getText().toString());
    }

    @Test public void backspaceRestoresTheDeletedWordOnce() {
        ime.type("Ech bi grad z Lozärn ");
        deleteWord();
        assertEquals("Ech bi grad z ", editor.getText().toString());
        key(ime.getString(R.string.backspace)).performClick();
        assertEquals("Ech bi grad z Lozärn ", editor.getText().toString());
        key(ime.getString(R.string.backspace)).performClick();
        assertEquals("Ech bi grad z Lozärn", editor.getText().toString());
    }

    @Test public void deletionUndoWorksBeforeANonWhitespaceCharacter() {
        editor.setText("alphabeta");
        editor.setSelection(5);
        deleteWord();
        assertEquals("beta", editor.getText().toString());
        key(ime.getString(R.string.backspace)).performClick();
        assertEquals("alphabeta", editor.getText().toString());
    }

    @Test public void deletionUndoSurvivesTheDeletionSelectionUpdate() {
        editor.setText("alpha beta");
        editor.setSelection(5);
        deleteWord();
        assertEquals(" beta", editor.getText().toString());
        ime.onUpdateSelection(5, 5, 0, 0, -1, -1);
        key(ime.getString(R.string.backspace)).performClick();
        assertEquals("alpha beta", editor.getText().toString());
    }

    @Test public void movedCursorDoesNotRestoreDeletedWordElsewhere() {
        editor.setText("alpha beta");
        editor.setSelection(5);
        deleteWord();
        assertEquals(" beta", editor.getText().toString());
        ime.onUpdateSelection(5, 5, 0, 0, -1, -1);
        editor.setSelection(5);
        ime.onUpdateSelection(0, 0, 5, 5, -1, -1);
        key(ime.getString(R.string.backspace)).performClick();
        assertEquals(" bet", editor.getText().toString());
    }

    // Text that merely ends the same way is not the place the word came from.
    @Test public void deletionUndoDoesNotFireWhenOnlyASuffixMatches() {
        editor.setText("alpha beta");
        editor.setSelection(10);
        deleteWord();
        assertEquals("alpha ", editor.getText().toString());
        ime.onUpdateSelection(10, 10, 6, 6, -1, -1);
        editor.setText("xxalpha ");
        editor.setSelection(8);
        ime.onUpdateSelection(6, 6, 8, 8, -1, -1);
        key(ime.getString(R.string.backspace)).performClick();
        assertEquals("xxalpha", editor.getText().toString());
    }

    @Test public void deletionUndoRestoresBeforeAFollowingWord() {
        editor.setText("one alpha beta");
        editor.setSelection(10);
        deleteWord();
        assertEquals("one beta", editor.getText().toString());
        key(ime.getString(R.string.backspace)).performClick();
        assertEquals("one alpha beta", editor.getText().toString());
    }

    @Test public void changedFollowingTextDoesNotRestoreDeletedWord() {
        editor.setText("alpha beta");
        editor.setSelection(5);
        deleteWord();
        assertEquals(" beta", editor.getText().toString());
        editor.getText().replace(1, 5, "gamma");
        assertEquals(" gamma", editor.getText().toString());
        key(ime.getString(R.string.backspace)).performClick();
        assertEquals(" gamma", editor.getText().toString());
    }

    @Test public void deletionUndoRequestsAtMostFortyOneUnitsAfterCursor() {
        String rightText = "x".repeat(120);
        String original = "alpha " + rightText;
        editor.setText(original);
        editor.setSelection(5);
        connection.maxAfter = 0;
        deleteWord();
        assertEquals(" " + rightText, editor.getText().toString());
        // docs/guide.md promises at most 41 units after the cursor.
        assertTrue("requested right window " + connection.maxAfter, connection.maxAfter <= 41);
        key(ime.getString(R.string.backspace)).performClick();
        assertEquals(original, editor.getText().toString());
        assertTrue("requested right window " + connection.maxAfter, connection.maxAfter <= 41);
    }

    @Test public void deletionUndoNormalizesASplitSurrogateWindow() {
        String prefix = "prefix 😀 ";
        String original = prefix + "a".repeat(94);
        editor.setText(original);
        editor.setSelection(original.length());
        deleteWord();
        assertEquals(prefix, editor.getText().toString());
        key(ime.getString(R.string.backspace)).performClick();
        assertEquals(original, editor.getText().toString());
    }

    @Test public void deletionUndoRestoresInALongMessage() {
        String original = "abcd ".repeat(28) + "Lozärn ";
        editor.setText(original);
        editor.setSelection(original.length());
        deleteWord();
        assertEquals("abcd ".repeat(28), editor.getText().toString());
        key(ime.getString(R.string.backspace)).performClick();
        assertEquals(original, editor.getText().toString());
    }

    @Test public void wordDeletionSkipsInactiveEditors() {
        editor.setText("ech ha ");
        ime.onFinishInputView(true);
        deleteWord();
        assertEquals("ech ha ", editor.getText().toString());
    }

    @Test public void spaceMovesTheCursorOneCharacterPerStep() {
        StringBuilder moves = new StringBuilder();
        Keyboard board = new Keyboard(ime, new Keyboard.Listener() {
            @Override public void type(String text) {}
            @Override public void backspace() {}
            @Override public void deleteWord() {}
            @Override public void doubleSpace() {}
            @Override public void saveWord(String word) {}
            @Override public void enter() {}
            @Override public void choose(String word) {}
            @Override public void switchKeyboard() {}
            @Override public void cursorSettled() {}
            @Override public void arrow(int code, boolean select) {
                moves.append(code == KeyEvent.KEYCODE_DPAD_RIGHT ? 'R' : 'L');
            }
            @Override public void requestPredictions() {}
            @Override public void edit(Keyboard.Edit action) {}
            @Override public void paste(String text) {}
        }, new Clips(ime, new Preferences(ime), () -> {}, () -> {}));
        board.start(false, false, EditorInfo.IME_ACTION_DONE, false);
        View space = find(board, ime.getString(R.string.space));
        assertNotNull(space);
        assertEquals(ime.getString(R.string.cursor_left), label(space, R.id.cursor_left));
        assertEquals(ime.getString(R.string.cursor_right), label(space, R.id.cursor_right));
        assertEquals(List.of(R.id.cursor_left, R.id.cursor_right), appActions(space));
        assertEquals("Space", space.getContentDescription());
        assertTrue(space.performAccessibilityAction(R.id.cursor_right, null));
        assertTrue(space.performAccessibilityAction(R.id.cursor_left, null));
        assertTrue(space.performAccessibilityAction(R.id.cursor_left, null));
        assertEquals("RLL", moves.toString());
        assertTrue(space.performAccessibilityAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK.getId(), null));
        assertEquals("RLL", moves.toString());
    }

    @Test public void shiftTogglesCapsLockWithoutDoubleTapping() {
        View shift = key(ime.getString(R.string.shift));
        assertEquals(ime.getString(R.string.caps), label(shift, R.id.caps_lock));
        assertEquals(List.of(R.id.caps_lock), appActions(shift));
        perform(ime.getString(R.string.shift), R.id.caps_lock);
        assertEquals(ime.getString(R.string.caps), shift.getContentDescription());
        assertTrue(keyboard.uppercase());
        assertTrue(key("H").performClick());
        assertTrue(key("O").performClick());
        assertTrue(key("I").performClick());
        assertTrue(key(ime.getString(R.string.space)).performClick());
        assertTrue(key("S").performClick());
        assertEquals("HOI S", editor.getText().toString());
        perform(ime.getString(R.string.caps), R.id.caps_lock);
        assertEquals(ime.getString(R.string.shift), shift.getContentDescription());
        assertFalse(keyboard.uppercase());
        assertTrue(key("h").performClick());
        assertEquals("HOI Sh", editor.getText().toString());
    }

    @Test public void letterDigitAndSuggestionKeysOfferOnlyTheirClick() {
        for (String name : new String[]{"a", "ü", "1", "?123", ime.getString(R.string.choose)}) {
            assertEquals(name, List.of(), appActions(key(name)));
        }
        assertTrue(key("a").performAccessibilityAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK.getId(), null));
        assertEquals("a", editor.getText().toString());
        ime.type(" Soo");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(List.of(), appActions(key("Soorsi")));
        assertTrue(key("Soorsi").performAccessibilityAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK.getId(), null));
        assertEquals("a Soorsi ", editor.getText().toString());
    }

    @Test public void symbolLayersKeepTheAction() {
        assertTrue(key("?123").performClick());
        editor.setText("12 34");
        editor.setSelection(5);
        deleteWord();
        assertEquals("12 ", editor.getText().toString());
        assertTrue(key("=<").performClick());
        editor.setText("a.b");
        editor.setSelection(3);
        deleteWord();
        assertEquals("", editor.getText().toString());
        assertTrue(key("ABC").performClick());
        assertEquals(List.of(R.id.delete_word), appActions(key(ime.getString(R.string.backspace))));
    }

    @Test public void restrictedFieldsKeepOrdinaryBackspaceAndReadNothing() {
        int text = InputType.TYPE_CLASS_TEXT;
        int[][] fields = {
                {text | InputType.TYPE_TEXT_VARIATION_PASSWORD, 0},
                {text | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, 0},
                {text | InputType.TYPE_TEXT_VARIATION_URI, 0},
                {text | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 0},
                {text | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0},
                {text, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING},
                {InputType.TYPE_CLASS_NUMBER, 0},
                {InputType.TYPE_CLASS_PHONE, 0}};
        for (int[] field : fields) {
            start(field[0], field[1]);
            View backspace = key(ime.getString(R.string.backspace));
            assertEquals("inputType " + field[0] + " options " + field[1], List.of(), appActions(backspace));
            assertFalse(backspace.performAccessibilityAction(R.id.delete_word, null));
            editor.setText("ech ha ");
            editor.setSelection(7);
            connection.reads = 0;
            connection.deletes = 0;
            // A cached TalkBack node could still reach the service; it then behaves like Backspace.
            ime.deleteWord();
            assertEquals("inputType " + field[0], 0, connection.reads);
            assertEquals("inputType " + field[0], 1, connection.deletes);
            assertEquals("inputType " + field[0], "ech ha", editor.getText().toString());
            editor.setText("");
        }
    }

    @Test public void splitPadDoesNotReadPrivateTextOrOfferLineMotion() {
        start(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE, 0);
        keyboard.measure(View.MeasureSpec.makeMeasureSpec(780, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        keyboard.layout(0, 0, 780, keyboard.getMeasuredHeight());
        View pad = key(ime.getString(R.string.trackpad));
        assertEquals(List.of(R.id.cursor_left, R.id.cursor_right, R.id.select_left, R.id.select_right),
                appActions(pad));
        connection.reads = 0;
        assertTrue(pad.performAccessibilityAction(R.id.select_left, null));
        assertTrue(pad.performAccessibilityAction(R.id.cursor_right, null));
        assertFalse(pad.performAccessibilityAction(R.id.cursor_up, null));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(0, connection.reads);
    }

    @Test public void sameActionSwitchingToAndFromPasswordRefreshesBackspace() {
        int text = InputType.TYPE_CLASS_TEXT;
        int action = EditorInfo.IME_ACTION_DONE;
        String erase = ime.getString(R.string.backspace);
        start(text, action);
        assertEquals(List.of(R.id.delete_word), appActions(key(erase)));
        start(text | InputType.TYPE_TEXT_VARIATION_PASSWORD, action);
        assertEquals(List.of(), appActions(key(erase)));
        start(text, action);
        assertEquals(List.of(R.id.delete_word), appActions(key(erase)));
    }

    @Test public void theNumberPadAdvertisesOnlyBackspace() {
        start(InputType.TYPE_CLASS_NUMBER, 0);
        assertEquals(List.of(), appActions(key(ime.getString(R.string.backspace))));
        assertFalse(keyboard.wantsSuggestions());
        start(InputType.TYPE_CLASS_TEXT, 0);
        assertEquals(List.of(R.id.delete_word), appActions(key(ime.getString(R.string.backspace))));
    }

    @Test public void aSelectionIsDeletedWithoutThePrecedingWord() {
        editor.setText("ech ha hüt");
        editor.setSelection(4, 6);
        deleteWord();
        assertEquals("ech  hüt", editor.getText().toString());
        assertEquals(1, connection.deletes);
        editor.setText("ech ha hüt");
        editor.setSelection(6, 4);
        deleteWord();
        assertEquals("ech  hüt", editor.getText().toString());
        // With nothing selected the word goes, as before.
        editor.setText("ech ha ");
        editor.setSelection(7);
        deleteWord();
        assertEquals("ech ", editor.getText().toString());
    }

    @Test public void aTokenLongerThanTheWindowKeepsTheEmojiWhole() {
        String token = "b".repeat(95);
        // The 96-unit window starts on the low surrogate of the emoji.
        editor.setText("z😀" + token);
        editor.setSelection(editor.length());
        deleteWord();
        assertEquals("z😀", editor.getText().toString());
        deleteWord();
        assertEquals("", editor.getText().toString());
        // A window that starts inside the emoji but holds a word boundary deletes only the last word.
        editor.setText("z😀 " + "b".repeat(90) + " ha ");
        editor.setSelection(editor.length());
        deleteWord();
        assertEquals("z😀 " + "b".repeat(90) + " ", editor.getText().toString());
        // An emoji before the cursor counts as one chunk with its neighbours.
        editor.setText("ech 😀 ");
        editor.setSelection(editor.length());
        deleteWord();
        assertEquals("ech ", editor.getText().toString());
    }

    @Test public void deletionUndoKeepsAWholeEmojiAtTheWindowBoundary() {
        String token = "b".repeat(95);
        String original = "z😀" + token;
        editor.setText(original);
        editor.setSelection(editor.length());
        deleteWord();
        assertEquals("z😀", editor.getText().toString());
        key(ime.getString(R.string.backspace)).performClick();
        assertEquals(original, editor.getText().toString());
    }

    @Test @Config(qualifiers="de-rCH-w360dp-h800dp-mdpi")
    public void germanActionLabels() {
        assertEquals("Wort löschen", label(key(ime.getString(R.string.backspace)), R.id.delete_word));
        View space = key(ime.getString(R.string.space));
        assertEquals("Cursor nach links", label(space, R.id.cursor_left));
        assertEquals("Cursor nach rechts", label(space, R.id.cursor_right));
        assertEquals(ime.getString(R.string.caps), label(key(ime.getString(R.string.shift)), R.id.caps_lock));
    }

    @Test public void spacebarIsOneKeyAtEveryWidth() {
        for (int width : new int[]{360, 780}) {
            keyboard.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            keyboard.layout(0, 0, width, keyboard.getMeasuredHeight());
            assertEquals(width == 780, keyboard.split());
            View space = key(ime.getString(R.string.space));
            assertEquals(List.of(R.id.cursor_left, R.id.cursor_right), appActions(space));
            ViewGroup bottom = (ViewGroup) space.getParent();
            int bars = 0;
            for (int i = 0; i < bottom.getChildCount(); i++) {
                if (ime.getString(R.string.space).contentEquals(
                        String.valueOf(bottom.getChildAt(i).getContentDescription()))) bars++;
            }
            assertEquals(1, bars);
        }
    }

    @Test public void focusIsIndependentFromPressedState() {
        View letter = key("a");
        assertFalse(letter.isFocused());
        assertFalse(letter.isPressed());
        // Request focus: the key should become focused without becoming pressed.
        letter.requestFocus();
        assertTrue(letter.isFocused());
        assertFalse(letter.isPressed());
        // A pressed key that also has focus should still report both states.
        letter.setPressed(true);
        assertTrue(letter.isFocused());
        assertTrue(letter.isPressed());
        letter.setPressed(false);
        assertTrue(letter.isFocused());
        assertFalse(letter.isPressed());
        // Clicking still works regardless of focus.
        assertTrue(letter.performClick());
        assertEquals("a", editor.getText().toString());
    }

    @Test public void accessibilityClickStillTypesAfterHaptic() {
        View letter = key("b");
        assertFalse(letter.isPressed());
        // performClick (as TalkBack or D-pad would trigger) should still type the letter.
        assertTrue(letter.performClick());
        assertEquals(android.view.HapticFeedbackConstants.KEYBOARD_TAP,
                shadowOf(letter).lastHapticFeedbackPerformed());
        assertEquals("b", editor.getText().toString());
        // A second click types again.
        assertTrue(letter.performClick());
        assertEquals("bb", editor.getText().toString());
    }

    @Test public void suggestionKeysAnnounceAsSuggestions() {
        // Type a prefix that produces suggestions.
        ime.type("Soo");
        shadowOf(Looper.getMainLooper()).idle();
        // Find a suggestion key with text.
        View suggestion = null;
        for (int i = 0; i < keyboard.getChildCount(); i++) {
            View bar = keyboard.getChildAt(i);
            if (bar instanceof ViewGroup group) {
                for (int j = 0; j < group.getChildCount(); j++) {
                    View child = group.getChildAt(j);
                    if (child instanceof TextView tv && tv.getVisibility() == View.VISIBLE
                            && tv.getText().length() > 0 && tv.getText().toString().matches("[A-Za-zäöüÄÖÜ]+")) {
                        suggestion = child;
                        break;
                    }
                }
            }
            if (suggestion != null) break;
        }
        assertNotNull("Expected a visible suggestion key", suggestion);
        String desc = suggestion.getContentDescription().toString();
        assertTrue(desc, desc.startsWith(ime.getString(R.string.suggestion) + ": "));
    }

    private void typeKeys(String keys) {
        for (char key : keys.toCharArray()) ime.type(String.valueOf(key));
    }
}
