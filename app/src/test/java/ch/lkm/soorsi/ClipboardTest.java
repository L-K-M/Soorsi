package ch.lkm.soorsi;

import static android.view.View.MeasureSpec.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Looper;
import android.os.PersistableBundle;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.EditText;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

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
@Config(sdk = 31, qualifiers = "w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ClipboardTest {
    private ServiceController<SoorsiService> controller;
    private SoorsiService ime;
    private Keyboard keyboard;
    private EditText editor;
    private EditorInfo info;
    private ClipboardManager clipboard;
    private final List<String> sent = new ArrayList<>();

    @Before public void setUp() throws Exception { open(); }

    private void open() throws Exception {
        controller = Robolectric.buildService(SoorsiService.class).create();
        ime = controller.get();
        ExecutorService loader = ReflectionHelpers.getField(ime, "loader");
        loader.submit(() -> {}).get(10, TimeUnit.SECONDS);
        settle();
        clipboard = ime.getSystemService(ClipboardManager.class);
        keyboard = (Keyboard) ime.onCreateInputView();
        editor = new EditText(ime);
        info = new EditorInfo();
        editor.setInputType(InputType.TYPE_CLASS_TEXT);
        InputConnection real = editor.onCreateInputConnection(info);
        ReflectionHelpers.setField(ime, "mStartedInputConnection", new InputConnectionWrapper(real, true) {
            @Override public boolean performContextMenuAction(int id) {
                sent.add(ime.getResources().getResourceEntryName(id));
                return super.performContextMenuAction(id);
            }
            @Override public boolean sendKeyEvent(KeyEvent event) {
                assertNotEquals(event.toString(), 0, event.getFlags() & KeyEvent.FLAG_KEEP_TOUCH_MODE);
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    sent.add(event.getKeyCode() == KeyEvent.KEYCODE_DEL ? "delete"
                            : event.getKeyCode() != KeyEvent.KEYCODE_Z ? "other"
                            : event.hasModifiers(KeyEvent.META_CTRL_ON) ? "ctrl+z"
                            : event.hasModifiers(KeyEvent.META_CTRL_ON | KeyEvent.META_SHIFT_ON) ? "ctrl+shift+z" : "z");
                }
                return super.sendKeyEvent(event);
            }
        });
        ime.onStartInputView(info, false);
        settle();
    }

    @After public void stop() { controller.destroy(); }

    private void settle() { shadowOf(Looper.getMainLooper()).idle(); }

    private void field(int type) {
        info.inputType = type;
        info.initialSelStart = editor.getSelectionStart();
        info.initialSelEnd = editor.getSelectionEnd();
        ime.onStartInput(info, false);
        ime.onStartInputView(info, false);
        settle();
    }

    private void copy(String text) {
        clipboard.setPrimaryClip(ClipData.newPlainText("", text));
        copiedAt(System.currentTimeMillis());
        settle();
    }

    // Robolectric stamps a copy with its own clock, which starts in 1970.
    private void copiedAt(long time) {
        ReflectionHelpers.callInstanceMethod(clipboard.getPrimaryClip().getDescription(), "setTimestamp",
                ReflectionHelpers.ClassParameter.from(long.class, time));
    }

    private void copySecret(String text) {
        ClipData clip = ClipData.newPlainText("", text);
        PersistableBundle extras = new PersistableBundle();
        extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
        clip.getDescription().setExtras(extras);
        clipboard.setPrimaryClip(clip);
        settle();
    }

    private String copied() {
        ClipData clip = clipboard.getPrimaryClip();
        return clip == null ? null : String.valueOf(clip.getItemAt(0).getText());
    }

    private String text(int id, Object... values) { return ime.getString(id, values); }

    private View find(View root, String name) {
        if (root.getVisibility() != View.VISIBLE) return null;
        if (name.contentEquals(String.valueOf(root.getContentDescription()))) return root;
        if (root instanceof TextView view && name.contentEquals(view.getText())) return root;
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = find(group.getChildAt(i), name);
                if (match != null) return match;
            }
        }
        return null;
    }

    private boolean shown(String name) { return find(keyboard, name) != null; }

    private View key(String name) {
        View key = find(keyboard, name);
        assertNotNull(name, key);
        return key;
    }

    private void tap(String name) {
        assertTrue(name, key(name).performClick());
        settle();
    }

    private void openClipboard() { tap(text(R.string.clipboard)); }

    /** The listed texts in reading order. Pinned ones carry a star. */
    private List<String> cards() {
        List<String> result = new ArrayList<>();
        ViewGroup grid = ReflectionHelpers.getField(ReflectionHelpers.getField(keyboard, "panel"), "grid");
        for (int i = 0; i < grid.getChildCount(); i++) {
            ViewGroup card = (ViewGroup) grid.getChildAt(i);
            String text = ((TextView) card.getChildAt(0)).getText().toString();
            boolean pinned = card.getChildAt(1).getContentDescription().toString().startsWith("Unpin");
            assertEquals(pinned ? View.INVISIBLE : View.VISIBLE, card.getChildAt(2).getVisibility());
            result.add(text + (pinned ? "*" : ""));
        }
        return result;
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
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private void touch(View view, int action) {
        long now = android.os.SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, view.getWidth() / 2f, view.getHeight() / 2f, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    @Test public void tappingACopyPastesItAndReturnsToTheLetters() {
        editor.setText("Adresse: ");
        editor.setSelection(9);
        copy("Bahnhofstrasse 12\n6210 Sursee");
        openClipboard();
        assertFalse(shown("q"));
        // Line breaks are flattened for reading only.
        assertEquals(List.of("Bahnhofstrasse 12 6210 Sursee"), cards());
        tap("Bahnhofstrasse 12 6210 Sursee");
        assertEquals("Adresse: Bahnhofstrasse 12\n6210 Sursee", editor.getText().toString());
        assertTrue(shown("q"));
        assertTrue(sent.isEmpty());
    }

    @Test public void aCopyReplacesTheSelection() {
        editor.setText("Hoi Peter!");
        editor.setSelection(4, 9);
        copy("Marie");
        openClipboard();
        tap("Marie");
        assertEquals("Hoi Marie!", editor.getText().toString());
    }

    @Test public void theLatestCopyLeadsThenPinsThenOlderCopies() {
        for (String text : List.of("one", "two", "three")) copy(text);
        openClipboard();
        assertEquals(List.of("three", "two", "one"), cards());
        tap(text(R.string.pin, "one"));
        assertEquals(List.of("three", "one*", "two"), cards());
        // Copying something again moves it up instead of listing it twice.
        copy("two");
        assertEquals(List.of("two", "one*", "three"), cards());
        copy("one");
        assertEquals(List.of("two", "one*", "three"), cards());
        tap(text(R.string.unpin, "one"));
        assertEquals(List.of("one", "two", "three"), cards());
    }

    @Test public void copiesExpireAfterAnHourAndPinsStay() {
        copy("early");
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(30));
        copy("pinned");
        copy("late");
        openClipboard();
        tap(text(R.string.pin, "pinned"));
        // The open list updates by itself.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(31));
        assertEquals(List.of("late", "pinned*"), cards());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(30));
        assertEquals(List.of("pinned*"), cards());
        // Android 12 still holds the copy, so say where it went.
        assertTrue(shown(text(R.string.clip_unlisted)));
        assertFalse(shown(text(R.string.clear_clips)));
    }

    @Test public void onlyPinsAreSaved() throws Exception {
        copy("secret plan");
        copy("IBAN");
        openClipboard();
        tap(text(R.string.pin, "IBAN"));
        for (String file : new String[]{"clipboard", "keyboard"}) {
            assertFalse(ime.getSharedPreferences(file, Context.MODE_PRIVATE).getAll().toString().contains("secret plan"));
        }
        clipboard.clearPrimaryClip();
        controller.destroy();
        open();
        openClipboard();
        assertEquals(List.of("IBAN*"), cards());
    }

    @Test public void privateCopiesAreNeverListedButPasteStillWorks() {
        copy("hello");
        copySecret("hunter2");
        openClipboard();
        assertEquals(List.of("hello"), cards());
        assertTrue(shown(text(R.string.clip_unlisted)));
        tap(text(R.string.paste));
        assertEquals("hunter2", editor.getText().toString());
        // Emptying a private copy must not take an older one with it.
        clipboard.clearPrimaryClip();
        settle();
        assertEquals(List.of("hello"), cards());
        assertFalse(shown(text(R.string.clip_unlisted)));
        assertFalse(key(text(R.string.paste)).isEnabled());
    }

    @Test public void anAppCanTakeItsCopyBack() {
        copy("keep");
        copy("one-time code");
        copy("");
        openClipboard();
        assertEquals(List.of("keep"), cards());
        assertFalse(key(text(R.string.paste)).isEnabled());
        // A pin is the user's own choice and stays.
        copy("pinned");
        tap(text(R.string.pin, "pinned"));
        clipboard.clearPrimaryClip();
        settle();
        assertEquals(List.of("keep", "pinned*"), cards());
    }

    @Test public void picturesAndVeryLongTextStayOutOfTheList() {
        copy("text");
        clipboard.setPrimaryClip(ClipData.newRawUri("", Uri.parse("content://pictures/1")));
        settle();
        openClipboard();
        assertEquals(List.of("text"), cards());
        assertTrue(shown(text(R.string.clip_unlisted)));
        assertTrue(key(text(R.string.paste)).isEnabled());
        copy("x".repeat(Clips.MAX_LENGTH + 1));
        assertEquals(List.of("text"), cards());
        copy("x".repeat(Clips.MAX_LENGTH));
        assertEquals(2, cards().size());
        copy(" \n ");
        assertEquals(2, cards().size());
    }

    @Test public void theListIsLimited() {
        IntStream.rangeClosed(1, Clips.MAX_RECENT + 5).forEach(i -> copy("copy " + i));
        openClipboard();
        assertEquals(Clips.MAX_RECENT, cards().size());
        assertEquals("copy 25", cards().get(0));
        assertEquals("copy 6", cards().get(Clips.MAX_RECENT - 1));
    }

    @Test public void copiesFromPrivateFieldsAreNotKept() {
        int text = InputType.TYPE_CLASS_TEXT;
        for (int type : new int[]{text | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                text | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, text | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD}) {
            field(type);
            copy("private " + type);
        }
        info.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        field(text);
        copy("incognito");
        // Hiding the keyboard does not leave the field.
        ime.onFinishInputView(false);
        copy("still incognito");
        info.imeOptions = 0;
        field(text);
        openClipboard();
        assertEquals(List.of(), cards());
        ime.onFinishInputView(true);
        ime.onFinishInput();
        copy("public");
        field(text);
        openClipboard();
        assertEquals(List.of("public"), cards());
    }

    @Test public void aLockedDeviceShowsNoCopies() {
        copy("hello");
        openClipboard();
        tap(text(R.string.pin, "hello"));
        KeyguardManager keyguard = ime.getSystemService(KeyguardManager.class);
        shadowOf(keyguard).setIsDeviceLocked(true);
        field(InputType.TYPE_CLASS_TEXT);
        openClipboard();
        assertEquals(List.of(), cards());
        assertTrue(shown(text(R.string.clips_locked)));
        assertFalse(shown(text(R.string.clear_clips)));
        shadowOf(keyguard).setIsDeviceLocked(false);
        field(InputType.TYPE_CLASS_TEXT);
        openClipboard();
        assertEquals(List.of("hello*"), cards());
    }

    @Test public void removingACopyAlsoTakesItOffTheClipboard() {
        copy("old");
        copy("new");
        openClipboard();
        tap(text(R.string.remove, "old"));
        assertEquals("new", copied());
        tap(text(R.string.remove, "new"));
        assertNull(copied());
        assertEquals(List.of(), cards());
        assertTrue(shown(text(R.string.clips_empty)));
        copy("a");
        copy("b");
        tap(text(R.string.pin, "a"));
        tap(text(R.string.clear_clips));
        assertNull(copied());
        assertEquals(List.of("a*"), cards());
        // A pinned copy survives Clear, also on the clipboard.
        copy("a");
        copy("c");
        copy("a");
        tap(text(R.string.clear_clips));
        assertEquals("a", copied());
        assertEquals(List.of("a*"), cards());
    }

    @Test public void historyCanBeTurnedOffAndBackOnFromTheList() {
        copy("before");
        openClipboard();
        tap(text(R.string.pin, "before"));
        copy("recent");
        new Preferences(ime).setClipboard(false);
        settle();
        assertEquals(List.of("before*"), cards());
        assertTrue(shown(text(R.string.clips_off)));
        copy("while off");
        assertEquals(List.of("before*"), cards());
        assertTrue(key(text(R.string.paste)).isEnabled());
        tap(text(R.string.turn_on));
        assertTrue(new Preferences(ime).clipboard());
        assertFalse(shown(text(R.string.turn_on)));
        assertEquals(List.of("while off", "before*"), cards());
    }

    @Test public void aNewKeyboardFindsTheCurrentCopy() throws Exception {
        copy("from another keyboard");
        controller.destroy();
        open();
        openClipboard();
        assertEquals(List.of("from another keyboard"), cards());
        // The hour counts from the copy, not from the switch to Soorsi.
        copiedAt(System.currentTimeMillis() - Clips.KEEP + 60_000);
        controller.destroy();
        open();
        openClipboard();
        assertEquals(1, cards().size());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2));
        assertEquals(List.of(), cards());
        copiedAt(System.currentTimeMillis() - 2 * Clips.KEEP);
        controller.destroy();
        open();
        openClipboard();
        assertEquals(List.of(), cards());
        assertTrue(shown(text(R.string.clip_unlisted)));
    }

    @Test public void actionsFillTheStripWhereThereAreNoSuggestions() {
        String paste = text(R.string.paste);
        assertFalse(shown(paste));
        for (int type : new int[]{InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI}) {
            field(type);
            assertTrue(shown(paste));
            assertFalse(key(paste).isEnabled());
        }
        copy("6210");
        assertTrue(key(paste).isEnabled());
        field(InputType.TYPE_CLASS_TEXT);
        assertFalse(shown(paste));
        tap("?123");
        assertTrue(shown(paste));
        tap("ABC");
        assertFalse(shown(paste));
    }

    @Test public void aLongerSelectionOffersCutAndCopyAndAWordOffersSpellings() {
        editor.requestFocus();
        editor.setText("ech ha grad schnell");
        editor.setSelection(0, 11);
        ime.onUpdateSelection(19, 19, 0, 11, -1, -1);
        settle();
        assertTrue(key(text(R.string.cut)).isEnabled());
        tap(text(R.string.copy));
        assertEquals(List.of("copy"), sent);
        assertEquals("ech ha grad", copied());
        editor.setSelection(12, 19);
        ime.onUpdateSelection(0, 11, 12, 19, -1, -1);
        settle();
        assertFalse(shown(text(R.string.copy)));
        // The clipboard button leads to the actions even then.
        openClipboard();
        assertTrue(key(text(R.string.cut)).isEnabled());
        assertEquals(List.of("ech ha grad"), cards());
        tap(text(R.string.cut));
        assertEquals("ech ha grad ", editor.getText().toString());
        ime.onUpdateSelection(12, 19, 12, 12, -1, -1);
        settle();
        assertFalse(key(text(R.string.cut)).isEnabled());
        assertFalse(key(text(R.string.copy)).isEnabled());
        assertEquals(List.of("schnell", "ech ha grad"), cards());
    }

    @Test public void editingKeysReachTheApp() {
        editor.setText("Hoi zäme");
        editor.setSelection(8);
        openClipboard();
        tap(text(R.string.undo_edit));
        tap(text(R.string.redo_edit));
        tap(text(R.string.select_all));
        assertEquals(List.of("ctrl+z", "ctrl+shift+z", "selectAll"), sent);
        assertEquals(0, editor.getSelectionStart());
        assertEquals(8, editor.getSelectionEnd());
        assertEquals("Hoi zäme", editor.getText().toString());
    }

    @Test public void selectingWithTheTrackpadStaysInTouchMode() {
        editor.setText("Hoi zäme");
        editor.setSelection(8);
        ime.arrow(KeyEvent.KEYCODE_DPAD_LEFT, true);
        ime.arrow(KeyEvent.KEYCODE_DPAD_LEFT, false);
        // Shift and the arrow, then the arrow alone. The connection above checks the flags.
        assertEquals(3, sent.size());
    }

    @Test public void terminalsGetPastedTextButNoShortcuts() {
        field(InputType.TYPE_NULL);
        copy("ls -la");
        for (int id : new int[]{R.string.undo_edit, R.string.redo_edit, R.string.select_all, R.string.cut}) {
            assertFalse(key(text(id)).isEnabled());
            assertFalse(key(text(id)).performClick());
        }
        ime.edit(Keyboard.Edit.UNDO);
        assertTrue(sent.isEmpty());
        tap(text(R.string.paste));
        assertEquals("ls -la", editor.getText().toString());
        assertTrue(sent.isEmpty());
    }

    @Test public void holdingTheClipboardButtonPastes() {
        copy("quick");
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            layOut(360);
            View button = key(text(R.string.clipboard));
            touch(button, MotionEvent.ACTION_DOWN);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600));
            touch(button, MotionEvent.ACTION_UP);
            settle();
            assertEquals("quick", editor.getText().toString());
            assertTrue(shown("q"));
            touch(button, MotionEvent.ACTION_DOWN);
            touch(button, MotionEvent.ACTION_UP);
            settle();
            assertFalse(shown("q"));
            // A slow press on an action still counts as a tap.
            View all = key(text(R.string.select_all));
            layOut(360);
            touch(all, MotionEvent.ACTION_DOWN);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900));
            touch(all, MotionEvent.ACTION_UP);
            settle();
            assertEquals(List.of("paste", "selectAll"), sent);
        }
    }

    @Test public void aCardThatMovesUnderTheFingerIsNotPasted() {
        copy("first");
        openClipboard();
        layOut(360);
        View card = key("first");
        touch(card, MotionEvent.ACTION_DOWN);
        copy("second");
        touch(card, MotionEvent.ACTION_UP);
        settle();
        assertEquals("", editor.getText().toString());
        assertEquals(List.of("second", "first"), cards());
    }

    @Test public void disabledActionsIgnoreTouches() {
        field(InputType.TYPE_CLASS_NUMBER);
        layOut(360);
        View cut = key(text(R.string.cut));
        touch(cut, MotionEvent.ACTION_DOWN);
        assertFalse(cut.isPressed());
        touch(cut, MotionEvent.ACTION_MOVE);
        assertFalse(cut.isPressed());
        touch(cut, MotionEvent.ACTION_UP);
        assertTrue(sent.isEmpty());
        // The next key still works.
        View five = key("5");
        touch(five, MotionEvent.ACTION_DOWN);
        touch(five, MotionEvent.ACTION_UP);
        assertEquals("5", editor.getText().toString());
    }

    @Test public void theClipboardReturnsToTheFieldsOwnKeys() {
        copy("079 123 45 67");
        field(InputType.TYPE_CLASS_PHONE);
        openClipboard();
        tap("123");
        assertTrue(shown("5"));
        assertFalse(shown("q"));
        openClipboard();
        tap("079 123 45 67");
        assertTrue(shown("5"));
        assertEquals("079 123 45 67", editor.getText().toString());
        openClipboard();
        tap(text(R.string.space));
        assertTrue(shown("5"));
        assertFalse(shown("q"));
        field(InputType.TYPE_CLASS_TEXT);
        ime.type("Soo");
        settle();
        assertTrue(shown(text(R.string.suggestion) + ": Soorsi"));
        openClipboard();
        tap(text(R.string.close_clipboard));
        assertTrue(shown(text(R.string.suggestion) + ": Soorsi"));
        // A new field never opens on the list.
        openClipboard();
        info.fieldId = 7;
        field(InputType.TYPE_CLASS_TEXT);
        assertTrue(shown("q"));
    }

    @Test public void theListKeepsBackspaceSpaceAndEnter() {
        copy("clip");
        ime.type("ab");
        openClipboard();
        tap(text(R.string.backspace));
        assertEquals(List.of("delete"), sent);
        assertTrue(shown("clip"));
        tap(text(R.string.space));
        assertEquals("ab ", editor.getText().toString());
        assertTrue(shown("q"));
    }

    @Test public void spaceDoesNotCorrectPastedText() {
        ime.type("vool");
        ime.type(" ");
        assertEquals("cool ", editor.getText().toString());
        copy("vool");
        openClipboard();
        tap("vool");
        ime.type(" ");
        assertEquals("cool vool ", editor.getText().toString());
        ime.edit(Keyboard.Edit.PASTE);
        ime.type(" ");
        assertEquals("cool vool vool ", editor.getText().toString());
    }

    @Test public void screenReadersHearNamesAndActions() {
        View button = key(text(R.string.clipboard));
        AccessibilityNodeInfo node = button.createAccessibilityNodeInfo();
        assertTrue(node.getActionList().stream().anyMatch(a ->
                a.getId() == AccessibilityNodeInfo.ACTION_LONG_CLICK && text(R.string.paste).contentEquals(a.getLabel())));
        copy("Znüni am nüni");
        assertTrue(button.performAccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, null));
        assertEquals("Znüni am nüni", editor.getText().toString());
        assertTrue(button.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null));
        View card = key("Znüni am nüni");
        View pin = key(text(R.string.pin, "Znüni am nüni"));
        assertTrue(card.createAccessibilityNodeInfo().getActionList().stream().anyMatch(a ->
                a.getId() == AccessibilityNodeInfo.ACTION_CLICK && text(R.string.paste).contentEquals(a.getLabel())));
        // The same button stays in place, so focus is not thrown back to the top.
        assertTrue(pin.performClick());
        settle();
        assertSame(pin, key(text(R.string.unpin, "Znüni am nüni")));
        assertTrue(card.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null));
        assertEquals("Znüni am nüniZnüni am nüni", editor.getText().toString());
    }

    @Test public void previewsAreShortAndWhole() {
        assertEquals("a b c", new Clips.Clip("  a\n\n b\tc ", false, false).preview(10));
        assertEquals("abcdefghij", new Clips.Clip("abcdefghij", false, false).preview(10));
        assertEquals("abcdefghij…", new Clips.Clip("abcdefghijk", false, false).preview(10));
        assertEquals("abcdefghi…", new Clips.Clip("abcdefghi😀 and more", false, false).preview(10));
        assertEquals("a…", new Clips.Clip("a" + " ".repeat(500) + "b", false, false).preview(10));
    }

    private void sampleClips() {
        copy("Znacht am sebni bi eus, bring doch no es Brot met");
        copy("CH93 0076 2011 6238 5295 7");
        copy("https://www.sursee.ch/veranstaltungen");
        copy("Rathausplatz, 6210 Sursee");
        copy("Chönd er mer bitte d Rechnig för de Dezämber nomol schecke? Ech ha si leider nömme gfonde. Merci vielmol ond en schöne Obig!");
        openClipboard();
        tap(text(R.string.pin, "Rathausplatz, 6210 Sursee"));
        tap(text(R.string.pin, "CH93 0076 2011 6238 5295 7"));
    }

    @Test public void clipboardFitsEveryThemeAndWidth() throws Exception {
        layOut(360);
        int height = keyboard.getHeight(), strip = keyboard.getChildAt(0).getHeight();
        View enter = ReflectionHelpers.getField(keyboard, "enterKey");
        int enterLeft = enter.getLeft();
        sampleClips();
        for (KeyTheme theme : KeyTheme.values()) {
            keyboard.applyTheme(theme);
            render(360, "clipboard-" + theme.name());
            assertEquals(height, keyboard.getHeight());
            assertEquals(strip, keyboard.getChildAt(0).getHeight());
            // Enter stays where it is on the letters.
            assertEquals(enterLeft, ((View) ReflectionHelpers.getField(keyboard, "enterKey")).getLeft(), 1);
        }
        keyboard.applyTheme(KeyTheme.MEMPHIS);
        render(320, "clipboard-320");
        for (Keyboard.Edit edit : Keyboard.Edit.values()) {
            assertTrue(edit.name(), key(text(edit.label)).getWidth() >= 44);
        }
        assertTrue(key(text(R.string.unpin, "Rathausplatz, 6210 Sursee")).getWidth() >= 48);
        assertTrue(key(text(R.string.remove, "https://www.sursee.ch/veranstaltungen")).getWidth() >= 48);
        render(780, "clipboard-780");
        View first = (View) key("CH93 0076 2011 6238 5295 7").getParent();
        View second = (View) key("Rathausplatz, 6210 Sursee").getParent();
        assertEquals(0, second.getLeft());
        assertTrue(first.getLeft() > 380);
        assertEquals(first.getHeight(), ((ViewGroup) first.getParent()).getChildAt(0).getHeight());
        assertEquals(View.GONE, ((View) ReflectionHelpers.getField(keyboard, "pad")).getVisibility());
        View bar = key(text(R.string.space));
        assertTrue(bar.getWidth() > 250);
        field(InputType.TYPE_CLASS_NUMBER);
        for (KeyTheme theme : KeyTheme.values()) {
            keyboard.applyTheme(theme);
            render(360, "actions-" + theme.name());
            assertEquals(strip, keyboard.getChildAt(0).getHeight());
        }
        field(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        render(780, "actions-780");
    }

    @Test @Config(qualifiers = "de-rCH-w320dp-h480dp-mdpi")
    public void emptyAndPrivateNotesFitInGerman() throws Exception {
        openClipboard();
        render(320, "clipboard-empty-de");
        copySecret("x");
        render(320, "clipboard-private-de");
        new Preferences(ime).setClipboard(false);
        settle();
        render(320, "clipboard-off-de");
    }

    @Test public void clipsGrowWithTheSystemFont() throws Exception {
        controller.destroy();
        var resources = org.robolectric.RuntimeEnvironment.getApplication().getResources();
        resources.getConfiguration().fontScale = 2;
        resources.updateConfiguration(resources.getConfiguration(), resources.getDisplayMetrics());
        open();
        sampleClips();
        render(320, "clipboard-font-2.0");
        View clip = key("Rathausplatz, 6210 Sursee");
        TextView label = (TextView) clip;
        assertEquals(30, label.getTextSize(), 0);
        assertTrue(clip.getHeight() >= label.getLayout().getLineBottom(label.getLineCount() - 1) + 12);
    }
}
