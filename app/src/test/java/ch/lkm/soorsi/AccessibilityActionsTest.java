package ch.lkm.soorsi;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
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
    }

    @After public void stop() { controller.destroy(); }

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
        deleteWord();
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
        assertEquals("", editor.getText().toString());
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
            @Override public void enter() {}
            @Override public void choose(String word) {}
            @Override public void switchKeyboard() {}
            @Override public void moveCursor(int direction) { moves.append(direction > 0 ? 'R' : 'L'); }
            @Override public void requestPredictions() {}
        });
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

    @Test public void symbolLayersAndTheNumberPadKeepTheActions() {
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
        info.inputType = InputType.TYPE_CLASS_NUMBER;
        ime.onStartInputView(info, true);
        editor.setText("079 12");
        editor.setSelection(6);
        deleteWord();
        assertEquals("079 ", editor.getText().toString());
        assertFalse(keyboard.wantsSuggestions());
    }

    @Test @Config(qualifiers="de-rCH-w360dp-h800dp-mdpi")
    public void germanActionLabels() {
        assertEquals("Wort löschen", label(key(ime.getString(R.string.backspace)), R.id.delete_word));
        View space = key(ime.getString(R.string.space));
        assertEquals("Cursor nach links", label(space, R.id.cursor_left));
        assertEquals("Cursor nach rechts", label(space, R.id.cursor_right));
        assertEquals(ime.getString(R.string.caps), label(key(ime.getString(R.string.shift)), R.id.caps_lock));
    }

    private void typeKeys(String keys) {
        for (char key : keys.toCharArray()) ime.type(String.valueOf(key));
    }
}
