package ch.lkm.soorsi;

import static android.view.View.MeasureSpec.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.slider.Slider;
import org.robolectric.shadows.ShadowDialog;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.text.Editable;
import android.text.Selection;
import android.text.InputType;
import android.view.KeyEvent;
import android.text.SpannableStringBuilder;
import android.view.View;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.inputmethod.BaseInputConnection;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputConnectionWrapper;
import android.widget.EditText;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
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

import ch.lkm.soorsi.Preferences.Size;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=31, qualifiers="w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class KeyboardTest {
    private ServiceController<SoorsiService> controller;
    private SoorsiService ime;
    private Keyboard keyboard;
    private EditText editor;
    private EditorInfo info;

    @Before public void setUp() throws Exception {
        controller = Robolectric.buildService(SoorsiService.class).create();
        ime = controller.get();
        // The IME loads the dictionaries on its worker, then publishes them on the main thread.
        ExecutorService loader = ReflectionHelpers.getField(ime, "loader");
        loader.submit(() -> {}).get(10, TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(ReflectionHelpers.getField(ime, "model"));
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
        assertEquals("teh ech ned ", editor.getText().toString());
        typeKeys("teh ");
        assertEquals("teh ech ned the ", editor.getText().toString());
    }

    @Test public void doubleSpaceRequiresAWord() {
        tap("Soorsi"); tap("Soorsi");
        assertEquals("  ", editor.getText().toString());
        new Preferences(ime).setAutoSpace(false);
        typeKeys("Hoi!");
        tap("Soorsi"); tap("Soorsi");
        assertEquals("  Hoi!  ", editor.getText().toString());
    }

    @Test public void doubleTapSpaceKeyInsertsPeriodAndSpace() {
        typeKeys("Hoi");
        // Two quick taps on the actual space key cap.
        tap("Soorsi");
        tap("Soorsi");
        assertEquals("Hoi. ", editor.getText().toString());
    }

    @Test public void doubleTapSpaceAutoCapitalizesNextWord() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        ime.onStartInputView(info, true);
        typeKeys("hoi");
        tap("Soorsi");
        tap("Soorsi");
        assertEquals("hoi. ", editor.getText().toString());
        assertTrue(keyboard.uppercase());
    }

    @Test public void doubleTapSpaceDoesNotFireInPasswordFields() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        ime.onStartInputView(info, true);
        assertFalse(keyboard.wantsSuggestions());
        typeKeys("ab");
        tap("Soorsi");
        tap("Soorsi");
        // In restricted fields, double-tap must produce two literal spaces, not ". " */
        assertEquals("ab  ", editor.getText().toString());
    }

    @Test public void doubleTapSpaceDoesNotFireWithNoPersonalizedLearning() {
        info.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        ime.onStartInputView(info, true);
        assertFalse(keyboard.wantsSuggestions());
        typeKeys("ab");
        tap("Soorsi");
        tap("Soorsi");
        assertEquals("ab  ", editor.getText().toString());
    }

    @Test public void doubleTapSpaceCursorMoveBetweenTapsKeepsLiteralSpace() {
        typeKeys("a b");
        tap("Soorsi"); // first tap inserts a space: "a b "
        assertEquals("a b ", editor.getText().toString());
        // Move the cursor onto an unrelated existing space BETWEEN the two taps.
        editor.setSelection(2);
        ime.onUpdateSelection(4, 4, 2, 2, 2, 4);
        tap("Soorsi"); // second tap must not replace the unrelated space at index 1
        assertEquals("a  b ", editor.getText().toString());
    }

    @Test public void doubleTapSpaceSelectionBetweenTapsBehavesLikeNormalSpace() {
        typeKeys("Hoi world");
        tap("Soorsi"); // first tap inserts a space: "Hoi world "
        assertEquals("Hoi world ", editor.getText().toString());
        // Select "world" BETWEEN the two taps.
        editor.setSelection(4, 9);
        ime.onUpdateSelection(10, 10, 4, 9, 4, 9);
        tap("Soorsi"); // second tap falls back to a normal space, replacing the selection
        assertEquals("Hoi   ", editor.getText().toString());
    }

    @Test public void doubleTapSpaceDoesNotAddExtraSpaces() {
        typeKeys("Hoi");
        tap("Soorsi");
        tap("Soorsi");
        assertEquals("Hoi. ", editor.getText().toString());
        // Type more text after — should not have double spaces.
        typeKeys("Welt");
        assertEquals("Hoi. Welt", editor.getText().toString());
    }

    @Test public void doubleSpaceWithoutTrailingSpaceJustTypesSpace() {
        ime.doubleSpace();
        assertEquals(" ", editor.getText().toString());
    }

    @Test public void doubleSpaceAfterCorrectionReplacesCorrectly() {
        typeKeys("vool");
        ime.type(" "); // corrects to "cool "
        assertEquals("cool ", editor.getText().toString());
        ime.doubleSpace();
        assertEquals("cool. ", editor.getText().toString());
    }

    @Test public void spaceTapInRestrictedFieldsReadsNoContextAndStoresNothing() {
        android.view.inputmethod.InputConnection real = ime.getCurrentInputConnection();
        int text = InputType.TYPE_CLASS_TEXT;
        int[] variations = {InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS};
        for (int variation : variations) {
            info.inputType = text | variation;
            info.imeOptions = 0;
            ime.onStartInputView(info, true);
            editor.setText("");
            editor.setSelection(0);
            assertRestrictedSpaceTap(real, "variation " + variation);
        }
        info.inputType = text;
        info.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        ime.onStartInputView(info, true);
        editor.setText("");
        editor.setSelection(0);
        assertRestrictedSpaceTap(real, "no personalized learning");
    }

    private void assertRestrictedSpaceTap(android.view.inputmethod.InputConnection real, String label) {
        assertFalse(label, keyboard.wantsSuggestions());
        java.util.concurrent.atomic.AtomicInteger reads = new java.util.concurrent.atomic.AtomicInteger();
        ReflectionHelpers.setField(ime, "mStartedInputConnection",
                new android.view.inputmethod.InputConnectionWrapper(real, true) {
                    @Override public CharSequence getTextBeforeCursor(int n, int flags) {
                        reads.incrementAndGet();
                        return super.getTextBeforeCursor(n, flags);
                    }
                });
        ime.type("a");
        ime.type(" ");
        ime.type(" ");
        assertEquals(label, "a  ", editor.getText().toString());
        ime.moveCursor(-1);
        assertEquals(label, 0, reads.get());
        assertNull(label, ReflectionHelpers.getField(ime, "spaceContext"));
    }

    @Test public void doubleSpaceFallsBackToLiteralSpaceWhenDeleteFails() {
        typeKeys("Hoi");
        tap("Soorsi"); // first tap inserts a space: "Hoi "
        assertEquals("Hoi ", editor.getText().toString());
        android.view.inputmethod.InputConnection real = ime.getCurrentInputConnection();
        ReflectionHelpers.setField(ime, "mStartedInputConnection",
                new android.view.inputmethod.InputConnectionWrapper(real, true) {
                    @Override public boolean deleteSurroundingText(int beforeLength, int afterLength) {
                        return false;
                    }
                });
        tap("Soorsi"); // second tap fires doubleSpace, but the editor refuses the delete
        assertEquals("Hoi  ", editor.getText().toString());
    }

    @Test public void doubleSpaceDoesNotFireWithUnreportedSelection() {
        typeKeys("ab cd xy");
        editor.setSelection(5);
        tap("Soorsi"); // first tap inserts a space at 5: "ab cd  xy"
        assertEquals("ab cd  xy", editor.getText().toString());
        // Select " x" (indices 6-7) WITHOUT notifying the IME: no onUpdateSelection
        // call, simulating a selection-update callback that has not arrived yet.
        editor.setSelection(6, 8);
        tap("Soorsi"); // second tap must not run the shortcut over the selection
        assertEquals("ab cd  y", editor.getText().toString());
    }

    private void typeKeys(String keys) {
        for (char key : keys.toCharArray()) ime.type(String.valueOf(key));
    }

    @Test public void unfinishedTextFromAnotherKeyboardIsKept() {
        InputConnection ic = ime.getCurrentInputConnection();
        ic.setComposingText("Grüezi", 1);
        ime.onStartInputView(info, false);
        ime.type(" ");
        ime.type("zäme");
        assertEquals("Grüezi zäme", editor.getText().toString());
    }

    @Test public void switchingBetweenTextFieldsKeepsTheKeys() {
        View before = letter("q");
        assertNotNull(before);
        // Ordinary text in both fields: same layer, same return action, same address key.
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE;
        ime.onStartInputView(info, false);
        assertSame(before, letter("q"));
        assertSame(before, ((ViewGroup) keyboard.getChildAt(2)).getChildAt(0));
    }

    @Test public void aNewReturnActionOrAddressKeyRebuildsTheKeys() {
        View before = letter("q");
        info.imeOptions = EditorInfo.IME_ACTION_SEND;
        ime.onStartInputView(info, false);
        assertNotSame(before, letter("q"));
        assertNotNull(find(keyboard, ime.getString(R.string.send)));
        // The same field again needs nothing, and the redrawn key survives it.
        View send = find(keyboard, ime.getString(R.string.send));
        ime.onStartInputView(info, false);
        assertSame(send, find(keyboard, ime.getString(R.string.send)));

        // An email field swaps the comma for an at sign, so the bottom row has to be rebuilt.
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
        ime.onStartInputView(info, false);
        assertNotNull(find(keyboard, "@"));
        assertNull(find(keyboard, ","));
    }

    @Test public void aReusedKeyboardStillFollowsTheNewField() {
        ime.type("Hoi");
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(suggestionText().isEmpty());
        // Sentence capitalisation arrives with the new field, not with the keys.
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        editor.setText("hoi. ");
        editor.setSelection(5);
        ime.onStartInputView(info, false);
        assertTrue(keyboard.uppercase());
        assertEquals("Q", ((TextView) letter("Q")).getText().toString());
        // Suggestions from the previous field never survive into the new one.
        assertTrue(suggestionText().isEmpty());
    }

    private void deliverBackspaceKey() {
        editor.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL));
        editor.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL));
        ReflectionHelpers.setField(ime, "mStartedInputConnection", editor.onCreateInputConnection(info));
    }

    @Test public void dictionaryCorrectionAndColdStart() {
        Prediction loaded = ReflectionHelpers.getField(ime, "model");
        ReflectionHelpers.setField(ime, "model", null);
        typeKeys("wprld.");
        assertEquals("wprld. ", editor.getText().toString());
        ReflectionHelpers.setField(ime, "model", loaded);
        typeKeys("wprld Giten chunsvh! trst guet adn ");
        assertEquals("wprld. world Guten chunsch! trst guet adn ", editor.getText().toString());
    }

    @Test public void punctuationAfterWordsAndCorrections() {
        typeKeys("Hey,ech finds vool!");
        assertEquals("Hey, ech finds cool! ", editor.getText().toString());
        ime.backspace();
        assertEquals("Hey, ech finds vool", editor.getText().toString());
        ime.type(" ");
        assertEquals("Hey, ech finds vool ", editor.getText().toString());
        typeKeys("Vool. thsi eshc dnake;");
        assertEquals("Hey, ech finds vool Cool. this esch danke; ", editor.getText().toString());
    }

    @Test public void nonLetterSlipsCorrectWholeWordsAndUndoRestoresTheLiteral() {
        typeKeys("h3llo w9rld Gu5en ch7nsch e,ample ti.e ");
        assertEquals("hello world Guten chunsch example time ", editor.getText().toString());
        ime.backspace();
        assertEquals("hello world Guten chunsch example ti. e", editor.getText().toString());
        ime.type(" ");
        assertTrue(editor.getText().toString().endsWith("ti. e "));
    }

    @Test public void digitSuggestionWorksWithoutAutomaticEditsAndChecksTheFullToken() {
        Preferences prefs = new Preferences(ime);
        prefs.setCorrect(false);
        typeKeys("h3llo");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("hello", firstSuggestion());
        find(keyboard.getChildAt(0), "hello").performClick();
        assertEquals("hello ", editor.getText().toString());
        typeKeys("h3llo e,ample ");
        assertEquals("hello h3llo e, ample ", editor.getText().toString());
        prefs.setCorrect(true);
        prefs.setAutoSpace(false);
        typeKeys("e,ample!");
        assertTrue(editor.getText().toString().endsWith("example!"));
    }

    @Test public void backspaceUndoesATappedCorrectionButNotACompletion() {
        typeKeys("h3llo");
        shadowOf(Looper.getMainLooper()).idle();
        ime.choose("hello");
        assertEquals("hello ", editor.getText().toString());
        ime.backspace();
        assertEquals("h3llo", editor.getText().toString());
        // The restored spelling is kept when the word is finished again.
        ime.type(" ");
        assertEquals("h3llo ", editor.getText().toString());

        editor.setText("");
        editor.setSelection(0);
        ime.onStartInputView(info, false);
        typeKeys("Ech ha grad s Up");
        shadowOf(Looper.getMainLooper()).idle();
        ime.choose("Update");
        assertEquals("Ech ha grad s Update ", editor.getText().toString());
        ime.backspace();
        assertEquals("Ech ha grad s Update", editor.getText().toString());
    }

    @Test public void nonLetterSlipsRespectExplicitSpacesNumbersAddressesAndPrivateFields() {
        typeKeys("MP3 a1b2 2026 3.14 e, ample ti. e I'm don't test1 www.h3llo.ch test@h3llo.org ");
        assertEquals("MP3 a1b2 2026 3.14 e, ample ti. e I'm don't test1 www.h3llo.ch test@h3llo.org ",
                editor.getText().toString());
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        ime.onStartInputView(info, false);
        typeKeys("h3llo ti.e ");
        assertTrue(editor.getText().toString().endsWith("h3llo ti.e "));
    }

    @Test public void punctuationSlipIncludesTheAutomaticallyInsertedSpaceAndCapital() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        ime.onStartInputView(info, false);
        typeKeys("Ti.E");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Ti. E", editor.getText().toString());
        assertEquals("Time", firstSuggestion());
        ime.type("!");
        assertEquals("Time! ", editor.getText().toString());
        ime.backspace();
        assertEquals("Ti. E", editor.getText().toString());
    }

    @Test public void digitAndPunctuationNearMissesUsePhysicalEdges() {
        layOut(keyboard, 360);
        tap("h");
        View digit = find(keyboard.getChildAt(1), "3");
        touchAt(digit, MotionEvent.ACTION_DOWN, digit.getWidth() * .3f, digit.getHeight() - 1);
        touchAt(digit, MotionEvent.ACTION_UP, digit.getWidth() * .3f, digit.getHeight() - 1);
        tap("l"); tap("l"); tap("o"); tap(ime.getString(R.string.space));
        tap("t"); tap("i");
        View dot = find(keyboard.getChildAt(5), ".");
        touchAt(dot, MotionEvent.ACTION_DOWN, 1, 1);
        touchAt(dot, MotionEvent.ACTION_UP, 1, 1);
        tap("e"); ime.type("!");
        assertEquals("hello time! ", editor.getText().toString());
    }

    @Test public void questionAndExclamationOnSymbolLayer() {
        tap("v"); tap("o"); tap("o"); tap("l");
        tap("?123"); tap("?"); tap("!");
        assertEquals("cool?! ", editor.getText().toString());
        tap("Soorsi"); tap("j"); tap("o"); tap("."); tap("."); tap(".");
        assertEquals("cool?! jo... ", editor.getText().toString());
        tap(ime.getString(R.string.backspace));
        assertEquals("cool?! jo...", editor.getText().toString());
    }

    @Test public void symbolPagesKeepACommaAndAFullStop() {
        typeKeys("Hoi");
        tap("?123");
        assertNull(find(keyboard, "'"));
        assertNotNull(find(keyboard, ","));
        tap(".");
        assertEquals("Hoi. ", editor.getText().toString());

        editor.setText("");
        editor.setSelection(0);
        ime.onStartInputView(info, false);
        typeKeys("Ja");
        tap("?123");
        tap("=<");
        assertNull(find(keyboard, "'"));
        assertNotNull(find(keyboard, "_"));
        tap(".");
        assertEquals("Ja. ", editor.getText().toString());
    }

    @Test public void noExtraSpacesInNumbersLinksOrBeforeClosingMarks() {
        typeKeys("Ziit:12:30, 3.14 4,50 27.12.2026 (echt!) Ja.");
        assertEquals("Ziit: 12:30, 3.14 4,50 27.12.2026 (echt!) Ja. ", editor.getText().toString());
        String addresses = "https://soorsi.ch/a?b=1 www.example.org test@soorsi.ch";
        typeKeys(addresses);
        assertTrue(editor.getText().toString().endsWith(addresses));
    }

    @Test public void digitSeparatorDoesNotLeaveTransientSpace() {
        typeKeys("12:");
        assertEquals("12:", editor.getText().toString());
        typeKeys("30");
        assertEquals("12:30", editor.getText().toString());
        editor.setText("");
        editor.setSelection(0);
        typeKeys("4,");
        assertEquals("4,", editor.getText().toString());
        typeKeys("50");
        assertEquals("4,50", editor.getText().toString());
        editor.setText("");
        editor.setSelection(0);
        typeKeys("Note: 12: next");
        assertEquals("Note: 12: next", editor.getText().toString());
        editor.setText("");
        editor.setSelection(0);
        typeKeys("-5,");
        assertEquals("-5,", editor.getText().toString());
        typeKeys("50");
        assertEquals("-5,50", editor.getText().toString());
        editor.setText("");
        editor.setSelection(0);
        typeKeys("+5:");
        assertEquals("+5:", editor.getText().toString());
        typeKeys("30");
        assertEquals("+5:30", editor.getText().toString());
    }

    // English abbreviations keep their dots tight, while German "z. B.", a capital
    // "I." and names like "Hans A. Meier" still get their space after the period.
    @Test public void englishAbbreviationsKeepTheirDotsTight() {
        typeKeys("e.g. i.e. z. B. I. Hans A. Meier");
        assertEquals("e.g. i.e. z. B. I. Hans A. Meier", editor.getText().toString());
    }

    // "i" and "e" also end sentences, so only the second letter and its dot close the gap.
    @Test public void aLoneLetterStillEndsASentence() {
        info.inputType |= InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        editor.setInputType(info.inputType);
        ime.onStartInputView(info, false);
        typeKeys("Das isch guet, i.");
        assertEquals("Das isch guet, i. ", editor.getText().toString());
        assertTrue(keyboard.uppercase());
        typeKeys("Es goht.");
        assertEquals("Das isch guet, i. Es goht. ", editor.getText().toString());
        editor.setText("");
        typeKeys("Vitamin e.");
        assertEquals("Vitamin e. ", editor.getText().toString());
        // Shift came on after the first dot, so the second letter is usually a capital.
        typeKeys("G");
        assertEquals("Vitamin e. G", editor.getText().toString());
        typeKeys(".");
        assertEquals("Vitamin e.g. ", editor.getText().toString());
        assertFalse(keyboard.uppercase());
        // Backspace undoes the join, as it does for an address.
        ime.backspace();
        assertEquals("Vitamin e. G", editor.getText().toString());
    }

    @Test public void abbreviationsCloseOnlyWhereTheyStandAlone() {
        for (String[] typed : new String[][]{
                {"(e.g.", "(e.g. "}, {"wie.g.", "wie. g. "}, {"a.i.e.", "a. i.e. "}, {"e.g.,", "e.g., "},
                {"i.e. net income", "i.e. net income"}, {"i.e.net income", "i.e. net income"},
                {"e.g.meier@example.ch", "e.g.meier@example.ch"}, {"i.g.", "i. g. "}}) {
            editor.setText("");
            ime.onStartInputView(info, false);
            typeKeys(typed[0]);
            assertEquals(typed[0], typed[1], editor.getText().toString());
        }
        new Preferences(ime).setAutoSpace(false);
        shadowOf(Looper.getMainLooper()).idle();
        editor.setText("");
        typeKeys("e.g. i. e.");
        assertEquals("e.g. i. e.", editor.getText().toString());
    }

    @Test public void dottedEmailLocalPartsStayTogetherInChatFields() {
        typeKeys("first.last@example.com müller.Hans@example.ch first.middle.last@example.org");
        assertEquals("first.last@example.com müller.Hans@example.ch first.middle.last@example.org",
                editor.getText().toString());
    }

    @Test public void dottedEmailDoesNotCrossSentenceSpaces() {
        editor.setText("Hoi. ");
        editor.setSelection(editor.getText().length());
        typeKeys("a.b@example.ch");
        assertEquals("Hoi. a.b@example.ch", editor.getText().toString());

        editor.setText("");
        editor.setSelection(0);
        typeKeys("Hoi. a.b");
        editor.setSelection(1);
        editor.setSelection(editor.getText().length());
        typeKeys("@example.ch");
        assertEquals("Hoi. a.b@example.ch", editor.getText().toString());

        editor.setText("");
        editor.setSelection(0);
        typeKeys("Hoi. a@example.ch");
        assertEquals("Hoi. a@example.ch", editor.getText().toString());

        editor.setText("");
        editor.setSelection(0);
        typeKeys("Hoi. hans@example.ch");
        assertEquals("Hoi. hans@example.ch", editor.getText().toString());
    }

    @Test public void dottedAddressesRespectExplicitSpacesAndBackspace() {
        typeKeys("hoi. First.Lasx");
        ime.backspace();
        deliverBackspaceKey();
        typeKeys("t@");
        assertEquals("hoi. First.Last@", editor.getText().toString());
        ime.backspace();
        assertEquals("hoi. First. Last", editor.getText().toString());
    }

    @Test public void onlyJoinCompletedDomainEndingsAfterAnAutomaticSpace() {
        typeKeys("Hoi.Chunsch hüt?gib soorsi.Ch example.com/docs");
        assertEquals("Hoi. Chunsch hüt? gib soorsi.Ch example.com/docs", editor.getText().toString());
        typeKeys(" Hoi. Ch de.de Soorsi.ch ");
        assertTrue(editor.getText().toString().endsWith("Hoi. Ch de. de Soorsi.ch "));
        ime.backspace();
        assertTrue(editor.getText().toString().endsWith("Soorsi. ch"));
    }

    @Test public void domainJoinPreservesTypedCasing() {
        typeKeys("Example.Ch ");
        assertEquals("Example.Ch ", editor.getText().toString());
        typeKeys("Test.COM ");
        assertTrue(editor.getText().toString().endsWith("Test.COM "));
        typeKeys("MiXeD.OrG ");
        assertTrue(editor.getText().toString().endsWith("MiXeD.OrG "));
    }

    @Test public void completedDomainsJoinBeforeClosingPunctuation() {
        String[][] cases = {
                {"soorsi.Ch,", "soorsi.Ch, "},
                {"soorsi.Ch, ", "soorsi.Ch, "},
                {"soorsi.Ch.", "soorsi.Ch. "},
                {"soorsi.Ch!", "soorsi.Ch! "},
                {"soorsi.Ch;", "soorsi.Ch; "},
                {"soorsi.Ch…", "soorsi.Ch… "},
                {"soorsi.Ch)", "soorsi.Ch)"},
        };
        for (String[] test : cases) {
            editor.setText("");
            editor.setSelection(0);
            ime.onStartInputView(info, false);
            typeKeys(test[0]);
            assertEquals(test[0], test[1], editor.getText().toString());
        }
    }

    @Test public void domainColonStaysOpenForPorts() {
        typeKeys("soorsi.Ch:");
        assertEquals("soorsi. Ch: ", editor.getText().toString());
    }

    @Test public void domainPunctuationRespectsAutomaticSpacing() {
        Preferences prefs = new Preferences(ime);
        typeKeys("soorsi.Ch");
        prefs.setAutoSpace(false);
        try {
            typeKeys(",");
            assertEquals("soorsi.Ch,", editor.getText().toString());
        } finally {
            prefs.setAutoSpace(true);
        }
    }

    @Test public void addressEndingJoinsBeforePunctuation() {
        typeKeys("Lueg uf soorsi.ch, denn");
        assertEquals("Lueg uf soorsi.ch, denn", editor.getText().toString());
        typeKeys(" soorsi.ch!");
        assertEquals("Lueg uf soorsi.ch, denn soorsi.ch! ", editor.getText().toString());
        typeKeys("(soorsi.ch) und soorsi.ch.");
        assertEquals("Lueg uf soorsi.ch, denn soorsi.ch! (soorsi.ch) und soorsi.ch. ",
                editor.getText().toString());
        // A slash still continues the address instead of ending it.
        typeKeys(" soorsi.ch/a");
        assertTrue(editor.getText().toString().endsWith(" soorsi.ch. soorsi.ch/a"));
    }

    @Test public void aJoinedEndingUndoesAndFollowsTheSpacingSetting() {
        typeKeys("Lueg uf soorsi.ch,");
        assertEquals("Lueg uf soorsi.ch, ", editor.getText().toString());
        ime.backspace();
        assertEquals("Lueg uf soorsi. ch", editor.getText().toString());
        editor.setText("");
        editor.setSelection(0);
        new Preferences(ime).setAutoSpace(false);
        ime.onStartInputView(info, false);
        typeKeys("Hoi soorsi.ch,denn");
        assertEquals("Hoi soorsi.ch,denn", editor.getText().toString());
    }

    @Test public void joiningADomainDoesNotDuplicateAnExistingSpace() {
        typeKeys(" denn");
        editor.setSelection(0);
        typeKeys("soorsi.Ch,");
        assertEquals("soorsi.Ch, denn", editor.getText().toString());
    }

    @Test public void backspaceCanRetryAPartialDomainEnding() {
        typeKeys("soorsi.Ch");
        assertEquals("soorsi. Ch",
                ime.getCurrentInputConnection().getTextBeforeCursor(96, 0).toString());
        assertEquals(new AutoSpace("soorsi. ", "Ch", "soorsi. Ch"),
                ReflectionHelpers.getField(ime, "automaticSpace"));
        ime.backspace();
        assertEquals(new AutoSpace("soorsi. ", "C", "soorsi. C"),
                ReflectionHelpers.getField(ime, "automaticSpace"));
        deliverBackspaceKey();
        assertEquals("soorsi. C", editor.getText().toString());
        ime.type("h");
        assertEquals("soorsi. Ch", editor.getText().toString());
        assertEquals(new AutoSpace("soorsi. ", "Ch", "soorsi. Ch"),
                ReflectionHelpers.getField(ime, "automaticSpace"));
        var connection = ime.getCurrentInputConnection();
        assertEquals("soorsi. Ch", connection.getTextBeforeCursor(96, 0).toString());
        assertEquals("", connection.getTextAfterCursor(1, 0).toString());
        ime.type(" ");
        assertEquals("soorsi.Ch ", editor.getText().toString());
    }

    @Test public void backspaceDoesNotRestoreDomainStateAfterCursorMoves() {
        typeKeys("soorsi.Ch");
        editor.setSelection(8);
        ime.onUpdateSelection(10, 10, 8, 8, 8, 10);
        ime.backspace();
        deliverBackspaceKey();
        assertEquals("soorsi.Ch", editor.getText().toString());
        ime.type("h");
        ime.type(" ");
        assertEquals("soorsi.h Ch", editor.getText().toString());
    }

    @Test public void personalWordsAndPrivateFieldsAlsoSkipCorrectionsOnPunctuation() {
        Preferences prefs = new Preferences(ime);
        prefs.change("Vool", true);
        ime.onStartInputView(info, true);
        typeKeys("vool!");
        assertEquals("vool! ", editor.getText().toString());
        info.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        ime.onStartInputView(info, true);
        typeKeys("teh.vool!");
        assertEquals("vool! teh.vool!", editor.getText().toString());
    }

    @Test public void spacingAndCorrectionAreIndependent() throws Exception {
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            View content = activity.get().findViewById(android.R.id.content);
            render(content,320,900,"typing-settings");
            Preferences prefs = new Preferences(ime);
            assertTrue(prefs.autoSpace());
            assertTrue(prefs.correct());
            find(content, ime.getString(R.string.auto_space)).performClick();
            assertFalse(prefs.autoSpace());
            typeKeys("vool!");
            assertEquals("cool!", editor.getText().toString());
            find(content, ime.getString(R.string.auto_space)).performClick();
            find(content, ime.getString(R.string.autocorrect)).performClick();
            assertFalse(prefs.correct());
            typeKeys(" vool.");
            assertEquals("cool! vool. ", editor.getText().toString());
        }
    }

    @Test public void existingTextAndSelectionsAreSafe() {
        ime.type("vool now");
        editor.setSelection(4);
        ime.type(".");
        assertEquals("cool. now", editor.getText().toString());
        editor.setSelection(2);
        ime.type(",");
        assertEquals("co,ol. now", editor.getText().toString());
        editor.setSelection(7,10);
        ime.type("!");
        assertEquals("co,ol. !", editor.getText().toString());
        editor.setSelection(0, editor.length());
        ime.type("Hey");
        ime.type("!");
        editor.setSelection(0);
        ime.type("?");
        assertEquals("?Hey! ", editor.getText().toString());
    }

    @Test public void capsAndSpacingAfterLongText() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        ime.onStartInputView(info, true);
        String prefix = "Ech ha grad ".repeat(10);
        ime.type(prefix);
        typeKeys("vool.");
        assertTrue(keyboard.uppercase());
        assertEquals(prefix + "cool. ", editor.getText().toString());
        ime.backspace();
        assertEquals(prefix + "vool", editor.getText().toString());
        typeKeys(". ");
        assertTrue(keyboard.uppercase());
        tap("H");
        assertEquals(prefix + "vool. H", editor.getText().toString());
        typeKeys("oi... ");
        assertEquals(prefix + "vool. Hoi... ", editor.getText().toString());
    }

    @Test public void tailDropsPairStraddlingWindowStart() throws Exception {
        // Build a string where the emoji's low surrogate falls exactly at the
        // 96-unit tail() boundary. "a"*95 + emoji (2 units) + "b"*95 = 192 units.
        // tail() start = 192 - 96 = 96, which is the emoji's low surrogate.
        String emoji = "🌄"; // U+1F304, surrogate pair in UTF-16
        String text = "a".repeat(95) + emoji + "b".repeat(95);
        assertEquals(192, text.length());
        assertTrue(Character.isLowSurrogate(text.charAt(96)));
        assertTrue(Character.isHighSurrogate(text.charAt(95)));

        java.lang.reflect.Method tail = SoorsiService.class.getDeclaredMethod("tail", String.class);
        tail.setAccessible(true);
        String result = (String) tail.invoke(null, text);

        // The split pair is dropped entirely, keeping the window within 96 units
        // so it matches what before() reads from the editor.
        assertEquals(95, result.length());
        assertEquals("b".repeat(95), result);
    }

    @Test public void tailKeepsPairFullyInsideWindow() throws Exception {
        String emoji = "🌄";
        // 192 units; the naive window starts on the emoji's high surrogate, so
        // the pair lies fully inside the window and must be kept.
        String text = "a".repeat(96) + emoji + "b".repeat(94);
        assertEquals(192, text.length());
        assertTrue(Character.isHighSurrogate(text.charAt(96)));
        java.lang.reflect.Method tail = SoorsiService.class.getDeclaredMethod("tail", String.class);
        tail.setAccessible(true);
        String result = (String) tail.invoke(null, text);
        assertEquals(96, result.length());
        assertTrue(result.startsWith(emoji));
    }

    @Test public void tailKeepsShortStringsIntact() throws Exception {
        java.lang.reflect.Method tail = SoorsiService.class.getDeclaredMethod("tail", String.class);
        tail.setAccessible(true);
        assertEquals("hello", (String) tail.invoke(null, "hello"));
        assertEquals("", (String) tail.invoke(null, ""));
    }

    @Test public void autoSpaceAbsorptionWithEmojiStraddlingContextBoundary() {
        String emoji = "🌄";
        // 96 UTF-16 units with the pair at units 1-2, so the context window after
        // appending ". " starts mid-pair.
        String prefix = "a" + emoji + "a".repeat(88) + " cool";
        assertEquals(96, prefix.length());
        editor.setText(prefix);
        editor.setSelection(prefix.length());
        ime.type(".");
        assertEquals(prefix + ". ", editor.getText().toString());
        // The pending automatic space must absorb this tap; a context mismatch
        // between tail() and before() would insert a second space.
        ime.type(" ");
        assertEquals(prefix + ". ", editor.getText().toString());
    }

    @Test public void undoCorrectionWithEmojiStraddlingContextBoundary() {
        String emoji = "🌄";
        String prefix = "a" + emoji + "a".repeat(88) + " vool";
        assertEquals(96, prefix.length());
        editor.setText(prefix);
        editor.setSelection(prefix.length());
        ime.type(".");
        assertEquals(prefix.substring(0, 92) + "cool. ", editor.getText().toString());
        // Backspace must restore the original word; a context mismatch would make
        // the undo fail and delete a single character instead.
        ime.backspace();
        assertEquals(prefix, editor.getText().toString());
    }

    private void moveTo(int position) {
        int old = editor.getSelectionStart();
        editor.setSelection(position);
        ime.onUpdateSelection(old, old, position, position, -1, -1);
    }

    @Test public void shiftFollowsTheCursorButKeepsATapOnShift() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        ime.onStartInputView(info, true);
        ime.type("Hoi zäme. ");
        ime.onUpdateSelection(0, 0, 10, 10, -1, -1);
        assertTrue(keyboard.uppercase());
        moveTo(6);
        assertFalse(keyboard.uppercase());
        moveTo(0);
        assertTrue(keyboard.uppercase());
        tap(ime.getString(R.string.shift));
        moveTo(10);
        assertFalse(keyboard.uppercase());
        tap("a");
        moveTo(0);
        assertTrue(keyboard.uppercase());
        tap(ime.getString(R.string.shift)); tap(ime.getString(R.string.shift));
        moveTo(6);
        assertTrue(keyboard.uppercase());
        assertEquals("Hoi zäme. a", editor.getText().toString());
    }

    @Test public void nameFieldsGetTheCapitalsTheyAskFor() {
        int words = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS;
        info.inputType = words | InputType.TYPE_TEXT_VARIATION_PERSON_NAME;
        ime.onStartInputView(info, false);
        assertFalse(keyboard.wantsSuggestions());
        assertTrue(keyboard.uppercase());
        tap("A"); tap("Soorsi");
        assertTrue(keyboard.uppercase());
        for (int variation : new int[]{InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_URI,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS}) {
            info.inputType = words | variation;
            ime.onStartInputView(info, false);
            assertFalse(keyboard.uppercase());
        }
    }

    @Test public void punctuationUpdatesCaseWhenAutomaticSpacingIsDisabled() {
        Preferences prefs = new Preferences(ime);
        prefs.setAutoSpace(false);
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        ime.onStartInputView(info, true);
        tap("H"); tap("e"); tap("y"); ime.type(" ");
        editor.setSelection(3);
        SentenceCaseConnection connection = new SentenceCaseConnection(editor);
        ReflectionHelpers.setField(ime, "mStartedInputConnection", connection);
        tap(".");
        assertEquals("Hey. ", editor.getText().toString());
        assertEquals(1, connection.capsQueries);
        assertTrue(keyboard.uppercase());
    }

    private static final class SentenceCaseConnection extends BaseInputConnection {
        final EditText editor;
        int capsQueries;

        SentenceCaseConnection(EditText editor) {
            super(editor, true);
            this.editor = editor;
        }

        @Override public int getCursorCapsMode(int requested) {
            capsQueries++;
            return editor.getText().toString().endsWith(". ") ? requested : 0;
        }

        @Override public boolean commitText(CharSequence text, int newCursor) {
            editor.getText().insert(editor.getSelectionStart(), text);
            return true;
        }
    }

    @Test public void sensitiveFields() {
        int text = InputType.TYPE_CLASS_TEXT;
        for (int variation : new int[]{InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS}) {
            info.inputType = text | variation;
            assertFalse(SoorsiService.predictionsAllowed(info));
            ime.onStartInputView(info, true);
            typeKeys("vool.");
            assertEquals("vool.", editor.getText().toString());
            editor.setText("");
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

    @Test public void restartingTheSameFieldKeepsLayerCapsLockAndUndo() {
        info.fieldId = 77;
        ime.onStartInputView(info, false);
        tap(ime.getString(R.string.shift)); tap(ime.getString(R.string.shift));
        tap("?123");
        ime.onStartInputView(info, true);
        tap("@"); tap("ABC"); tap("A");
        assertEquals("@A", editor.getText().toString());

        ime.onStartInputView(info, false);
        assertFalse(keyboard.uppercase());
        editor.setText("");
        typeKeys("vool ");
        ime.onStartInputView(info, true);
        ime.backspace();
        assertEquals("vool", editor.getText().toString());
        ime.onStartInputView(info, true);
        ime.type(" ");
        assertEquals("vool ", editor.getText().toString());
    }

    @Test public void anotherFieldStartsFresh() {
        tap("?123");
        info.fieldId = 7;
        ime.onStartInputView(info, true);
        tap("a");
        tap("?123");
        ime.onFinishInputView(false);
        ime.onStartInputView(info, true);
        tap("a");
        typeKeys(" vool ");
        info.fieldId = 8;
        ime.onStartInputView(info, true);
        assertNull(ReflectionHelpers.getField(ime, "undo"));
        assertEquals("aa cool ", editor.getText().toString());
    }

    @Test public void editorActionsUseTheFieldContractAndFallBackToEnter() {
        int[] actions = {EditorInfo.IME_ACTION_NEXT, EditorInfo.IME_ACTION_PREVIOUS,
                EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_SEND,
                EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_GO};
        int[] labels = {R.string.next, R.string.previous, R.string.search, R.string.send,
                R.string.done, R.string.go};
        for (int i = 0; i < actions.length; i++) {
            RecordingConnection connection = new RecordingConnection(editor, true);
            ReflectionHelpers.setField(ime, "mStartedInputConnection", connection);
            info.imeOptions = actions[i];
            ime.onStartInputView(info, true);
            assertEquals(ime.getString(labels[i]), find(keyboard, ime.getString(labels[i]))
                    .getContentDescription().toString());
            ime.enter();
            assertEquals(actions[i], connection.action);
            assertEquals(0, connection.keyCode);
        }

        RecordingConnection rejected = new RecordingConnection(editor, false);
        rejected.rejectAction = true;
        ReflectionHelpers.setField(ime, "mStartedInputConnection", rejected);
        info.imeOptions = EditorInfo.IME_ACTION_NEXT;
        ime.onStartInputView(info, true);
        ime.enter();
        assertEquals(EditorInfo.IME_ACTION_NEXT, rejected.action);
        assertEquals(KeyEvent.KEYCODE_ENTER, rejected.keyCode);

        for (int options : new int[]{EditorInfo.IME_ACTION_NONE, EditorInfo.IME_ACTION_UNSPECIFIED,
                EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_ENTER_ACTION}) {
            RecordingConnection noAction = new RecordingConnection(editor, true);
            ReflectionHelpers.setField(ime, "mStartedInputConnection", noAction);
            info.imeOptions = options;
            ime.onStartInputView(info, true);
            assertEquals(ime.getString(R.string.enter), find(keyboard, ime.getString(R.string.enter))
                    .getContentDescription().toString());
            ime.enter();
            assertEquals(0, noAction.action);
            assertEquals(KeyEvent.KEYCODE_ENTER, noAction.keyCode);
        }
    }

    @Test public void customEditorActionShowsAndAnnouncesTheFieldsLabel() {
        RecordingConnection connection = new RecordingConnection(editor, true);
        ReflectionHelpers.setField(ime, "mStartedInputConnection", connection);
        info.actionLabel = "Teile";
        info.actionId = 77;
        ime.onStartInputView(info, false);
        layOut(keyboard, 320);
        TextView action = (TextView) find(keyboard, "Teile");
        assertNotNull(action);
        assertEquals("Teile", action.getContentDescription().toString());
        assertEquals(android.text.TextUtils.TruncateAt.END, action.getEllipsize());
        assertEquals(2, action.getMaxLines());
        action.performClick();
        assertEquals(77, connection.action);
        tap("?123");
        assertNotNull(find(keyboard, "Teile"));
        tap("ABC");
        assertNotNull(find(keyboard, "Teile"));
    }

    @Test public void sameFieldRestartUpdatesTheCustomActionWithoutRebuildingRows() {
        info.fieldId = 77;
        info.imeOptions = EditorInfo.IME_ACTION_NONE;
        info.actionLabel = "Teile";
        info.actionId = 77;
        ime.onStartInputView(info, false);
        tap(ime.getString(R.string.shift));
        tap(ime.getString(R.string.shift));
        tap("?123");
        View digits = keyboard.getChildAt(1);

        info.actionLabel = "Absenden";
        info.actionId = 78;
        ime.onStartInputView(info, true);

        assertSame(digits, keyboard.getChildAt(1));
        assertEquals(Boolean.TRUE, ReflectionHelpers.getField(keyboard, "locked"));
        assertNotNull(find(keyboard, "ABC"));
        TextView action = (TextView) find(keyboard, "Absenden");
        assertNotNull(action);
        assertEquals("Absenden", action.getContentDescription().toString());
        assertNull(find(keyboard, "Teile"));

        info.actionLabel = null;
        info.actionId = 0;
        ime.onStartInputView(info, true);
        assertSame(digits, keyboard.getChildAt(1));
        TextView standard = (TextView) find(keyboard, ime.getString(R.string.enter));
        assertNotNull(standard);
        assertEquals("", standard.getText().toString());
        assertNull(find(keyboard, "Absenden"));

        tap("ABC");
        tap("A");
        assertEquals("A", editor.getText().toString());
    }

    @Test @Config(qualifiers="en-rUS-w320dp-h650dp-mdpi")
    public void customEditorActionEnglishNarrowPreview() throws IOException {
        info.actionLabel = "Send message";
        info.actionId = 77;
        ime.onStartInputView(info, false);
        render(keyboard, 320, 0, "custom-action-en-320");
        assertNotNull(find(keyboard, "Send message"));
    }

    @Test @Config(qualifiers="de-rCH-w780dp-h650dp-mdpi")
    public void customEditorActionGermanUnfoldedPreview() throws IOException {
        info.actionLabel = "Nachricht senden";
        info.actionId = 77;
        ime.onStartInputView(info, false);
        render(keyboard, 780, 0, "custom-action-de-780");
        assertNotNull(find(keyboard, "Nachricht senden"));
    }

    @Test public void numberPhoneAndDateFieldsNeverPredictOrCorrect() {
        int[] types = {InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_NUMBER,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED,
                InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_DATE,
                InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME};
        for (int type : types) {
            editor.setText("");
            info.inputType = type;
            ime.onStartInputView(info, true);
            assertFalse(keyboard.wantsSuggestions());
            assertNull(find(keyboard, "?123"));
            assertNotNull(find(keyboard, "+"));
            typeKeys("vool.");
            assertEquals("vool.", editor.getText().toString());
        }
    }

    @Test public void unidentifiedWebFieldsNeverShareCorrectionUndoOrPendingSpace() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT;
        info.fieldId = 42;
        ime.onStartInputView(info, false);
        typeKeys("vool!");
        assertEquals("cool! ", editor.getText().toString());
        ime.onStartInputView(info, true);
        ime.backspace();
        deliverBackspaceKey();
        assertEquals("cool!", editor.getText().toString());
    }

    @Test public void refusedMultilineInsertionNeverSendsHardwareEnter() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        info.imeOptions = EditorInfo.IME_ACTION_NONE;
        InputConnection refusing = new InputConnectionWrapper(ime.getCurrentInputConnection(), false) {
            @Override public boolean commitText(CharSequence text, int position) { return false; }
            @Override public boolean sendKeyEvent(KeyEvent key) {
                fail("A rejected newline must not send a draft");
                return false;
            }
        };
        ReflectionHelpers.setField(ime, "mStartedInputConnection", refusing);
        ime.onStartInputView(info, false);
        ime.enter();
    }

    private static final class RecordingConnection extends BaseInputConnection {
        int action, keyCode;
        boolean rejectAction;

        RecordingConnection(View target, boolean fullEditor) { super(target, fullEditor); }

        @Override public boolean performEditorAction(int action) {
            this.action = action;
            return !rejectAction;
        }

        @Override public boolean sendKeyEvent(KeyEvent event) {
            keyCode = event.getKeyCode();
            return true;
        }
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

    private List<Integer> recordKeys(InputConnection target) {
        List<Integer> keys = new ArrayList<>();
        ReflectionHelpers.setField(ime, "mStartedInputConnection", new InputConnectionWrapper(target, false) {
            @Override public boolean sendKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) keys.add(event.getKeyCode());
                return true;
            }
        });
        return keys;
    }

    @Test public void draggingSpaceNeverLeavesTheField() {
        List<Integer> keys = recordKeys(ime.getCurrentInputConnection());
        ime.moveCursor(1);
        ime.moveCursor(-1);
        ime.type("Hoi");
        ime.moveCursor(1);
        assertEquals(List.of(), keys);
        ime.moveCursor(-1);
        editor.setSelection(0);
        ime.moveCursor(-1);
        ime.moveCursor(1);
        editor.setSelection(0, 3);
        ime.moveCursor(1);
        assertEquals(List.of(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_RIGHT), keys);
    }

    @Test public void terminalsStillGetArrowKeys() {
        List<Integer> keys = recordKeys(new BaseInputConnection(editor, true) {
            private final Editable empty = new SpannableStringBuilder();
            @Override public Editable getEditable() { return empty; }
        });
        ime.moveCursor(-1);
        assertEquals(List.of(KeyEvent.KEYCODE_DPAD_LEFT), keys);
    }

    @Test public void mixedTypingAndShift() {
        tap(ime.getString(R.string.shift)); tap("Ü"); tap("ö"); tap("ä");
        tap("?123"); tap("9"); tap("!"); tap("ABC"); tap("z"); tap("y");
        assertEquals("Üöä9! zy", editor.getText().toString());
    }

    @Test public void vocabularyEditsReachTheRunningKeyboard() {
        typeKeys("Soor");
        shadowOf(Looper.getMainLooper()).idle();
        assertNull(find(keyboard, "Soorsisch"));
        new Preferences(ime).change("Soorsisch", true);
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(find(keyboard, "Soorsisch"));
        tap("Soorsisch");
        assertEquals("Soorsisch ", editor.getText().toString());
    }

    @Test public void vibrationSettingAlsoControlsSuggestionLongPress() {
        View suggestion = ((ViewGroup) keyboard.getChildAt(0)).getChildAt(1);
        Preferences settings = new Preferences(ime);
        settings.setHaptic(false);
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(suggestion.isHapticFeedbackEnabled());
        settings.setHaptic(true);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(suggestion.isHapticFeedbackEnabled());
    }

    @Test public void aChangingSuggestionCancelsThePendingHold() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            ime.type("Soo");
            shadowOf(Looper.getMainLooper()).idle();
            View suggestion = ((ViewGroup) keyboard.getChildAt(0)).getChildAt(1);
            touchAt(suggestion, MotionEvent.ACTION_DOWN, 12, 15);
            keyboard.suggest(new String[]{"Another", "", ""});
            holdFor(600);
            touchAt(suggestion, MotionEvent.ACTION_UP, 12, 15);
            assertFalse(new Preferences(ime).words().contains("Another"));
            assertEquals("Soo", editor.getText().toString());
        }
    }

    @Test public void holdingASuggestionSavesItAndTappingStillCompletes() throws Exception {
        ime.type("Soo");
        shadowOf(Looper.getMainLooper()).idle();
        View word = find(keyboard, "Soorsi");
        assertNotNull(word);
        Preferences prefs = new Preferences(ime);
        assertFalse(prefs.words().contains("Soorsi"));
        // A long press saves the word; the touch is consumed so no completion follows.
        assertTrue(word.performLongClick());
        assertEquals("Soo", editor.getText().toString());
        assertTrue(prefs.words().contains("Soorsi"));
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(ime.getString(R.string.remember, "Soorsi"), org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
        // A plain tap still completes and adds a space.
        tap("Soorsi");
        assertEquals("Soorsi ", editor.getText().toString());
    }

    @Test public void completionChecksCurrentText() throws Exception {
        ime.type("Soo");
        shadowOf(Looper.getMainLooper()).idle();
        tap("Soorsi");
        assertEquals("Soorsi ", editor.getText().toString());
        tap(".");
        assertEquals("Soorsi. ", editor.getText().toString());
        ime.type("hüt");
        shadowOf(Looper.getMainLooper()).idle();
        editor.setSelection(0);
        ime.choose("hüt");
        assertEquals("Soorsi. hüt", editor.getText().toString());
    }

    private void tapSoorsiSuggestion() {
        // The spacebar also says "Soorsi". Only a tap in the suggestion row tests completion.
        View suggestion = find(keyboard.getChildAt(0), "Soorsi");
        assertNotNull("Expected Soorsi in the suggestion row", suggestion);
        assertTrue(suggestion.performClick());
    }

    private void completeAt(String before, String after, String expected) {
        editor.setText(before + after);
        editor.setSelection(before.length());
        ime.requestPredictions();
        shadowOf(Looper.getMainLooper()).idle();
        tapSoorsiSuggestion();
        assertEquals(expected, editor.getText().toString());
    }

    @Test public void completionInsideAMessage() {
        completeAt("z Soors", " am See", "z Soorsi am See");
        completeAt("(z Soors", ")", "(z Soorsi)");
        completeAt("z Soors", ".", "z Soorsi.");
        completeAt("z Soors", "\nHoi", "z Soorsi \nHoi");
        completeAt("z Soors", "", "z Soorsi ");
    }

    @Test public void completionKeepsOneSpaceBeforeExistingWhitespace() {
        ime.type("Soo");
        shadowOf(Looper.getMainLooper()).idle();
        ime.type(" ");
        editor.setSelection(3);
        // This standalone EditText has no system IME binding to deliver the cursor change.
        ime.onUpdateSelection(4, 4, 3, 3, -1, -1);
        shadowOf(Looper.getMainLooper()).idle();
        tapSoorsiSuggestion();
        assertEquals("Soorsi ", editor.getText().toString());
    }

    @Test public void suggestionsReplaceBothHalvesOfATappedWord() {
        ime.type("Soo");
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(suggestionText().isEmpty());
        editor.setSelection(1);
        ime.onUpdateSelection(2, 2, 1, 1, -1, -1);
        shadowOf(Looper.getMainLooper()).idle();
        tapSoorsiSuggestion();
        assertEquals("Soorsi", editor.getText().toString());
    }

    @Test public void tappedWordKeepsItsPunctuationCaseAndNeighbours() throws Exception {
        editor.setText("Before (Vool), after!");
        for (int pos : new int[]{8, 10, 12}) {
            moveTo(pos);
            shadowOf(Looper.getMainLooper()).idle();
            assertNotNull(suggestionText(), find(keyboard.getChildAt(0), "Cool"));
        }
        moveTo(10);
        shadowOf(Looper.getMainLooper()).idle();
        render(keyboard, 360, 0, "word-replacement");
        find(keyboard.getChildAt(0), "Cool").performClick();
        assertEquals("Before (Cool), after!", editor.getText().toString());
        assertEquals(12, editor.getSelectionStart());
        moveTo(9);
        shadowOf(Looper.getMainLooper()).idle();
        assertFalse(suggestionText().isEmpty());
        assertNull(find(keyboard.getChildAt(0), "Cool"));
    }

    @Test public void selectedWordCanBeReplacedButPartialSelectionsCannot() {
        editor.setText("Ech bi z Soors.");
        editor.setSelection(9, 14);
        ime.onUpdateSelection(0, 0, 9, 14, -1, -1);
        shadowOf(Looper.getMainLooper()).idle();
        tapSoorsiSuggestion();
        assertEquals("Ech bi z Soorsi.", editor.getText().toString());
        editor.setSelection(10, 13);
        ime.onUpdateSelection(15, 15, 10, 13, -1, -1);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(suggestionText().isEmpty());
    }

    @Test public void collapsingASelectionAtItsStartRefreshesTheReplacementTarget() {
        editor.setText("Before Vool, after");
        editor.setSelection(7, 11);
        ime.onUpdateSelection(0, 0, 7, 11, -1, -1);
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(find(keyboard.getChildAt(0), "Cool"));
        editor.setSelection(7);
        ime.onUpdateSelection(7, 11, 7, 7, -1, -1);
        shadowOf(Looper.getMainLooper()).idle();
        find(keyboard.getChildAt(0), "Cool").performClick();
        assertEquals("Before Cool, after", editor.getText().toString());
    }

    @Test public void tappedWordsCanIncludeASingleDigitAndKeepSurroundingQuotes() {
        editor.setText("Try 'h3llo' or 'vool'!");
        moveTo(7);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("hello", firstSuggestion());
        find(keyboard.getChildAt(0), "hello").performClick();
        assertEquals("Try 'hello' or 'vool'!", editor.getText().toString());
        moveTo(18);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("cool", firstSuggestion());
        find(keyboard.getChildAt(0), "cool").performClick();
        assertEquals("Try 'hello' or 'cool'!", editor.getText().toString());
    }

    @Test public void tappedWordsOfferPersonalSpellingsAndCaseEvenForUnknownNames() {
        new Preferences(ime).prefer("isch", "esch");
        editor.setText("isch flürrixhüüsli");
        moveTo(1);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("esch", firstSuggestion());
        moveTo(10);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Flürrixhüüsli", firstSuggestion());
    }

    // A suggestion tap that shortens the word leaves the expected context shorter than
    // the editor's 96-unit window. The automatic space it added must still be recognized.
    @Test public void aShorterSuggestionKeepsJoiningPunctuationAndSpaces() {
        new Preferences(ime).prefer("issima", "esch");
        StringBuilder longText = new StringBuilder();
        while (longText.length() < 120) longText.append("text ");
        editor.setText(longText.toString());
        moveTo(editor.getText().length());
        for (char c : "issima".toCharArray()) {
            ime.type(String.valueOf(c));
            shadowOf(Looper.getMainLooper()).idle();
        }
        View esch = find(keyboard, "esch");
        assertNotNull("preference suggestion missing", esch);
        esch.performClick();
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(editor.getText().toString().endsWith("esch "));
        ime.type(".");
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(editor.getText().toString().endsWith("esch. "));
        ime.type("!");
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(editor.getText().toString().endsWith("esch.! "));
    }

    @Test public void aSpaceTapAfterAShorterSuggestionDoesNotDoubleTheSpace() {
        new Preferences(ime).prefer("issima", "esch");
        StringBuilder longText = new StringBuilder();
        while (longText.length() < 120) longText.append("text ");
        editor.setText(longText.toString());
        moveTo(editor.getText().length());
        for (char c : "issima".toCharArray()) {
            ime.type(String.valueOf(c));
            shadowOf(Looper.getMainLooper()).idle();
        }
        find(keyboard, "esch").performClick();
        shadowOf(Looper.getMainLooper()).idle();
        ime.type(" ");
        shadowOf(Looper.getMainLooper()).idle();
        String text = editor.getText().toString();
        assertTrue(text, text.endsWith("esch "));
        assertFalse(text, text.endsWith("esch  "));
    }

    @Test public void replacementChecksBothSidesAndSelectionAgainOnTap() {
        editor.setText("A vool here");
        moveTo(4);
        shadowOf(Looper.getMainLooper()).idle();
        assertNotNull(find(keyboard.getChildAt(0), "cool"));
        editor.getText().replace(4, 6, "lt");
        editor.setSelection(4);
        ime.choose("cool");
        assertEquals("A volt here", editor.getText().toString());
        moveTo(4);
        shadowOf(Looper.getMainLooper()).idle();
        editor.setSelection(4, 6);
        ime.choose("cool");
        assertEquals("A volt here", editor.getText().toString());
    }

    // The editor reports every selection change, as a phone does. The standalone
    // editor has no window, so the hardware key events Backspace sends are dropped
    // before they reach the text; apply the delete the way an editor would.
    private void installBackspaceKeys() {
        InputConnection base = (InputConnection) ReflectionHelpers.getField(ime, "mStartedInputConnection");
        ReflectionHelpers.setField(ime, "mStartedInputConnection", new InputConnectionWrapper(base, true) {
            @Override public boolean sendKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getKeyCode() == KeyEvent.KEYCODE_DEL) {
                    Editable text = editor.getEditableText();
                    int start = Selection.getSelectionStart(text), end = Selection.getSelectionEnd(text);
                    if (start == end && start > 0) text.delete(start - 1, end);
                    else if (start != end) text.delete(Math.min(start, end), Math.max(start, end));
                    return true;
                }
                return super.sendKeyEvent(event);
            }
        });
    }

    // Deleting the last letter of a near-miss word and retyping it must keep the
    // tap evidence. Without it the two-substitution correction to "what" is lost.
    @Test public void backspaceKeepsTheNearMissEvidenceForTheCorrection() {
        keyboard.applyHeight(130);
        layOut(keyboard, 580);
        installBackspaceKeys();
        String[] keys = {"w", "v", "a", "g"};
        float[][] spots = {{.5f, .5f}, {.88f, .06f}, {.5f, .5f}, {.5f, .05f}};
        int cursor = 0;
        for (int i = 0; i < keys.length; i++) {
            hit(keys[i], spots[i][0], spots[i][1]);
            ime.onUpdateSelection(cursor, cursor, ++cursor, cursor, -1, -1);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals("wvag", editor.getText().toString());
        assertEquals("what", firstSuggestion());
        ime.backspace();
        ime.onUpdateSelection(cursor, cursor, --cursor, cursor, -1, -1);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("wva", editor.getText().toString());
        hit("g", .5f, .05f);
        ime.onUpdateSelection(cursor, cursor, ++cursor, cursor, -1, -1);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("wvag", editor.getText().toString());
        assertEquals("what", firstSuggestion());
        ime.type(" ");
        ime.onUpdateSelection(cursor, cursor, ++cursor, cursor, -1, -1);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("what ", editor.getText().toString());
    }

    // A deletion at the end of a word is still typing, not a visit to an earlier word.
    @Test public void aDeletionAtTheWordEndIsNotARevisit() {
        installBackspaceKeys();
        int cursor = 0;
        for (char c : "Soor".toCharArray()) {
            ime.type(String.valueOf(c));
            ime.onUpdateSelection(cursor, cursor, ++cursor, cursor, -1, -1);
            shadowOf(Looper.getMainLooper()).idle();
        }
        assertEquals("Soorsi", firstSuggestion());
        ime.backspace();
        ime.onUpdateSelection(cursor, cursor, --cursor, cursor, -1, -1);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Soo", editor.getText().toString());
        assertNull(ReflectionHelpers.getField(ime, "wordEdit"));
        assertEquals("Soorsi", firstSuggestion());
    }

    // Deleting inside an earlier word keeps the replacement flow: the cursor stays
    // inside the word, and the armed wordEdit keeps its both-halves replacement.
    @Test public void aDeletionInsideAWordStillOffersReplacements() {
        installBackspaceKeys();
        editor.setText("Before (Vool), after!");
        moveTo(10);
        shadowOf(Looper.getMainLooper()).idle();
        ime.backspace();
        ime.onUpdateSelection(10, 10, 9, 9, -1, -1);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("Before (Vol), after!", editor.getText().toString());
        assertNotNull(ReflectionHelpers.getField(ime, "wordEdit"));
    }

    @Test public void aLookAtTheSymbolsKeepsTheSuggestions() {
        typeKeys("Ech ha grad s Up");
        shadowOf(Looper.getMainLooper()).idle();
        String offered = suggestionText();
        assertFalse(offered.isEmpty());
        tap("?123");
        tap("ABC");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(offered, suggestionText());
    }

    private String suggestionText() {
        ViewGroup bar = (ViewGroup) keyboard.getChildAt(0);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < bar.getChildCount(); i++) {
            text.append(((TextView) bar.getChildAt(i)).getText());
        }
        return text.toString();
    }

    private View letter(String value) {
        // A suggestion can have the same label as a key.
        for (int i = 2; i <= 4; i++) {
            View key = find(keyboard.getChildAt(i), value);
            if (key != null) return key;
        }
        throw new AssertionError("Missing letter " + value);
    }

    private void hit(String value, float x, float y) {
        View key = letter(value);
        touchAt(key, MotionEvent.ACTION_DOWN, key.getWidth() * x, key.getHeight() * y);
        touchAt(key, MotionEvent.ACTION_UP, key.getWidth() * x, key.getHeight() * y);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private String firstSuggestion() {
        return ((TextView) ((ViewGroup) keyboard.getChildAt(0)).getChildAt(1)).getText().toString();
    }

    @Test public void twoCloseTapsCanBeAcceptedOrCorrectedOnSpace() throws IOException {
        new Preferences(ime).setLearning(false);
        // V and H are on opposite halves in the split layout.
        for (int width : new int[]{320, 580}) {
            editor.setText("");
            ime.onStartInputView(info, false);
            keyboard.applyHeight(width == 320 ? 80 : 130);
            layOut(keyboard, width);
            hit("w", .5f, .5f);
            hit("v", .88f, .06f); // just below H on the staggered bottom row
            assertFalse(suggestionText().isEmpty());
            hit("a", .5f, .5f);
            assertNotNull(suggestionText(), find(keyboard.getChildAt(0), "what"));
            hit("g", .5f, .05f); // just below T
            assertEquals("wvag", editor.getText().toString());
            assertEquals("what", firstSuggestion());
            render(keyboard, width, 0, "near-miss-" + width);
            if (width == 320) {
                assertTrue(find(keyboard.getChildAt(0), "what").performClick());
                assertEquals("what ", editor.getText().toString());
            } else {
                ime.type(" ");
                assertEquals("what ", editor.getText().toString());
                ime.backspace();
                assertEquals("wvag", editor.getText().toString());
                ime.type(" ");
                assertEquals("wvag ", editor.getText().toString());
            }
        }
    }

    private void nearWhat(float depth) {
        layOut(keyboard, Math.round(360 * ime.getResources().getDisplayMetrics().density));
        hit("w", .5f, .5f);
        hit("v", .88f, depth);
        hit("a", .5f, .5f);
        hit("g", .5f, depth);
    }

    @Test @Config(qualifiers="w360dp-h800dp-xhdpi")
    public void typingExamplesInTheSetupField() throws IOException {
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            var app = activity.get();
            editor = app.findViewById(R.id.sample);
            editor.requestFocus();
            ReflectionHelpers.setField(ime, "mStartedInputConnection", editor.onCreateInputConnection(info));
            ime.onStartInputView(info, false);

            // Robolectric puts the app and IME in separate windows. Show the sample
            // field and keyboard together, as they would appear above the navigation bar.
            var screen = new android.widget.LinearLayout(app);
            screen.setOrientation(android.widget.LinearLayout.VERTICAL);
            screen.setBackgroundColor(app.getColor(R.color.paper));
            View field = (View) editor.getTag();
            ((ViewGroup) field.getParent()).removeView(field);
            var margins = new android.widget.LinearLayout.LayoutParams(-1, -2);
            margins.setMargins(44, 32, 44, 32);
            screen.addView(field, margins);
            screen.addView(keyboard);

            typeKeys("Ech ha grad s Up");
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals("Ech ha grad s Up", editor.getText().toString());
            assertEquals("Update", firstSuggestion());
            render(screen, 720, 0, "completion");
            tap("Update");
            assertEquals("Ech ha grad s Update ", editor.getText().toString());

            editor.setText("");
            ime.onStartInputView(info, false);
            keyboard.applyTheme(KeyTheme.SUNSET);
            typeKeys("Guess ");
            nearWhat(.05f);
            assertEquals("Guess wvag", editor.getText().toString());
            assertEquals("what", firstSuggestion());
            render(screen, 720, 0, "autocorrection");
            ime.type(" ");
            assertEquals("Guess what ", editor.getText().toString());
        }
    }

    @Test public void theSameTwoModerateMissesNeedMoreMatchingLetters() {
        nearWhat(.22f);
        ime.type(" ");
        assertEquals("wvag ", editor.getText().toString());
        nearWhat(.22f);
        typeKeys("ever!");
        assertEquals("wvag whatever! ", editor.getText().toString());
        ime.backspace();
        assertEquals("wvag wvagever", editor.getText().toString());
    }

    @Test public void suggestionsRemainOptionalWhenCorrectionIsOff() {
        new Preferences(ime).setCorrect(false);
        nearWhat(.05f);
        assertEquals("what", firstSuggestion());
        ime.type(" ");
        assertEquals("wvag ", editor.getText().toString());
    }

    @Test public void boundaryChecksTapEvidenceBeforeADelayedSelectionCallback() {
        ime.type("wvag ");
        nearWhat(.05f);
        assertEquals("what", firstSuggestion());
        editor.setSelection(4);
        ime.type(" ");
        assertEquals("wvag  wvag", editor.getText().toString());
    }

    @Test public void tapPositionDisambiguatesTheSameLetters() {
        // In "trst", R's left neighbour makes "test", S's left makes "trat".
        for (String expected : List.of("test", "trat")) {
            editor.setText("");
            ime.onStartInputView(info, false);
            layOut(keyboard, 360);
            hit("t", .5f, .5f);
            hit("r", expected.equals("test") ? .04f : .5f, .5f);
            hit("s", expected.equals("trat") ? .04f : .5f, .5f);
            hit("t", .5f, .5f);
            assertEquals("trst", editor.getText().toString());
            assertEquals(expected, firstSuggestion().toLowerCase(java.util.Locale.ROOT));
            ime.type(" ");
            assertEquals(expected + " ", editor.getText().toString());
        }
    }

    @Test public void slideAndRolloverKeepJustTheChosenKeysPosition() {
        layOut(keyboard, 360);
        hit("w", .5f, .5f);
        View c = letter("c"), v = letter("v");
        // Start on C, slide to the top right of V, then tap A before lifting.
        touchAt(c, MotionEvent.ACTION_DOWN, c.getWidth() / 2f, c.getHeight() / 2f);
        float end = v.getRight() - c.getLeft() - 2;
        touchAt(c, MotionEvent.ACTION_MOVE, end, 2);
        hit("a", .5f, .5f);
        touchAt(c, MotionEvent.ACTION_UP, end, 2);
        hit("g", .5f, .5f);
        assertEquals("wvag", editor.getText().toString());
        assertEquals("what", firstSuggestion());
        ime.backspace();
        deliverBackspaceKey();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("wva", editor.getText().toString());
        assertNotNull(suggestionText(), find(keyboard.getChildAt(0), "what"));
    }

    @Test public void privateFieldsAndEditorChangesDiscardTapHints() {
        layOut(keyboard, 360);
        hit("w", .5f, .5f);
        hit("v", .88f, .06f);
        WordTaps taps = ReflectionHelpers.getField(ime, "taps");
        assertTrue(taps.alternatives("wv").containsKey("wh"));
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        ime.onStartInputView(info, false);
        assertEquals("", ReflectionHelpers.getField(taps, "word"));
        editor.setText("");
        layOut(keyboard, 360);
        hit("w", .5f, .5f);
        hit("v", .88f, .06f);
        assertEquals("wv", editor.getText().toString());
        assertTrue(suggestionText().isEmpty());
        assertEquals("", ReflectionHelpers.getField(taps, "word"));
    }

    @Test public void identicalTextElsewhereDoesNotReuseTapHints() {
        ime.type("trst ");
        layOut(keyboard, 360);
        hit("t", .5f, .5f);
        hit("r", .04f, .5f);
        hit("s", .5f, .5f);
        hit("t", .5f, .5f);
        assertTrue("test".equalsIgnoreCase(firstSuggestion()));
        moveTo(4);
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("trat", firstSuggestion());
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

    @Test public void enterWritesALineBreakOrRunsTheFieldsAction() {
        List<String> sent = new ArrayList<>();
        ReflectionHelpers.setField(ime, "mStartedInputConnection",
                new InputConnectionWrapper(ime.getCurrentInputConnection(), false) {
            @Override public boolean sendKeyEvent(KeyEvent event) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) sent.add("key " + event.getKeyCode());
                return true;
            }
            @Override public boolean performEditorAction(int action) { return sent.add("action " + action); }
        });
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES;
        info.imeOptions = EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_ENTER_ACTION;
        ime.onStartInputView(info, false);
        typeKeys("Hoi.");
        ime.enter();
        assertEquals("Hoi.\n", editor.getText().toString());
        assertEquals(List.of(), sent);
        assertTrue(keyboard.uppercase());

        info.imeOptions = EditorInfo.IME_ACTION_SEND;
        ime.onStartInputView(info, false);
        ime.enter();
        info.actionLabel = "Teile";
        info.actionId = 77;
        ime.onStartInputView(info, false);
        ime.enter();
        info.actionLabel = null;
        info.inputType = InputType.TYPE_CLASS_TEXT;
        info.imeOptions = EditorInfo.IME_ACTION_UNSPECIFIED;
        ime.onStartInputView(info, false);
        ime.enter();
        assertEquals(List.of("action " + EditorInfo.IME_ACTION_SEND, "action 77", "key " + KeyEvent.KEYCODE_ENTER), sent);
        assertEquals("Hoi.\n", editor.getText().toString());
    }

    private void touchAt(View v, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(10, 10, action, x, y, 0);
        v.dispatchTouchEvent(event);
        event.recycle();
    }

    // The IME sends Delete and D-pad key events through the InputConnection; a recording
    // proxy counts them even though an unattached editor drops the events themselves.
    private InputConnection counting(EditorInfo info, List<KeyEvent> sent) {
        InputConnection target = editor.onCreateInputConnection(info);
        return (InputConnection) Proxy.newProxyInstance(InputConnection.class.getClassLoader(),
                new Class[]{InputConnection.class}, (proxy, method, args) -> {
                    if (method.getName().equals("sendKeyEvent") && args[0] != null) {
                        sent.add((KeyEvent) args[0]);
                    }
                    try { return method.invoke(target, args); }
                    catch (InvocationTargetException e) { throw e.getCause(); }
                });
    }

    private static long countKey(List<KeyEvent> sent, int code) {
        return sent.stream().filter(e -> e.getKeyCode() == code && e.getAction() == KeyEvent.ACTION_UP).count();
    }

    // The repeating delete reschedules itself, so the virtual clock must move in small
    // steps for each repost to become due.
    private void holdFor(long totalMs) {
        for (int tick = 0; tick * 70 < totalMs; tick++) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(70));
        }
    }

    @Test public void touchAndCancel() {
        View button = find(keyboard, "ä");
        touch(button, MotionEvent.ACTION_DOWN, 12);
        touch(button, MotionEvent.ACTION_UP, 12);
        touch(button, MotionEvent.ACTION_DOWN, 12);
        touch(button, MotionEvent.ACTION_CANCEL, 12);
        assertEquals("ä", editor.getText().toString());
    }

    // A press still held when the field restarts must not commit into the new field.
    @Test public void fieldRestartCancelsTheHeldKey() {
        touch(find(keyboard, "a"), MotionEvent.ACTION_DOWN, 5);
        keyboard.start(false, true, 0, false, ",");
        touch(find(keyboard, "b"), MotionEvent.ACTION_DOWN, 5);
        touch(find(keyboard, "b"), MotionEvent.ACTION_UP, 5);
        assertEquals("b", editor.getText().toString());
    }

    @Test public void switchingFieldsCancelsASlideEvenWhenKeysAreReused() {
        layOut(keyboard, 360);
        View a = letter("a"), s = letter("s");
        float target = s.getLeft() - a.getLeft() + s.getWidth() / 2f;
        touchAt(a, MotionEvent.ACTION_DOWN, a.getWidth() / 2f, 15);
        touchAt(a, MotionEvent.ACTION_MOVE, target, 15);
        assertTrue(s.isPressed());
        info.fieldId = 42;
        ime.onStartInputView(info, false);
        assertSame(a, letter("a"));
        assertFalse(s.isPressed());
        touchAt(a, MotionEvent.ACTION_UP, target, 15);
        tap("b");
        assertEquals("b", editor.getText().toString());
    }

    @Test public void enterOnlyFieldDoesNotAdvertiseACustomAction() {
        info.actionLabel = "Publish";
        info.actionId = 77;
        info.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION;
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        ime.onStartInputView(info, false);
        assertNull(find(keyboard, "Publish"));
        tap(ime.getString(R.string.enter));
        assertEquals("\n", editor.getText().toString());
    }

    // Enter ends the word like a space in a field that takes the line break as text,
    // so the last word can still be corrected there — and Backspace takes it back.
    @Test public void enterCorrectsTheLastWordInAMultilineField() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        info.imeOptions = EditorInfo.IME_ACTION_NONE;
        ime.onStartInputView(info, false);
        nearWhat(.05f);
        assertEquals("wvag", editor.getText().toString());
        assertEquals("what", firstSuggestion());
        ime.enter();
        assertEquals("what\n", editor.getText().toString());
        // Backspace undoes the correction together with the line break, as with a space.
        ime.backspace();
        assertEquals("wvag", editor.getText().toString());
        // The restored spelling is protected: Enter again keeps it instead of re-correcting.
        ime.enter();
        assertEquals("wvag\n", editor.getText().toString());
    }

    // Chat apps often name Send as the action but keep it off Enter, which then writes a
    // line break. The last word is corrected there too.
    @Test public void enterCorrectsTheLastWordWhenTheAppKeepsSendOffEnter() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        info.imeOptions = EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_ENTER_ACTION;
        ime.onStartInputView(info, false);
        nearWhat(.05f);
        assertEquals("wvag", editor.getText().toString());
        ime.enter();
        assertEquals("what\n", editor.getText().toString());
        ime.backspace();
        assertEquals("wvag", editor.getText().toString());
    }

    // A restored spelling stays protected on the next Enter, even when the shallow
    // correction would match without any tap evidence (vool -> cool needs none).
    @Test public void enterKeepsARestoredSpellingProtected() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        info.imeOptions = EditorInfo.IME_ACTION_NONE;
        ime.onStartInputView(info, false);
        typeKeys("vool");
        ime.enter();
        assertEquals("cool\n", editor.getText().toString());
        ime.backspace();
        assertEquals("vool", editor.getText().toString());
        ime.enter();
        assertEquals("vool\n", editor.getText().toString());
    }

    // A tracked non-letter slip is corrected on Enter too, and the restore stays protected.
    @Test public void enterCorrectsANonLetterSlipAndKeepsTheRestore() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        info.imeOptions = EditorInfo.IME_ACTION_NONE;
        ime.onStartInputView(info, false);
        typeKeys("h3llo");
        ime.enter();
        assertEquals("hello\n", editor.getText().toString());
        ime.backspace();
        assertEquals("h3llo", editor.getText().toString());
        ime.enter();
        assertEquals("h3llo\n", editor.getText().toString());
    }

    // Pasted text keeps its protection too: Enter must not correct its last word.
    @Test public void enterKeepsPastedTextProtected() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        info.imeOptions = EditorInfo.IME_ACTION_NONE;
        ime.onStartInputView(info, false);
        ime.paste("vool");
        ime.enter();
        assertEquals("vool\n", editor.getText().toString());
    }

    // A field with its own action (Send, Go, …) submits on Enter and is never rewritten.
    @Test public void enterInAFieldWithAnActionDoesNotRewriteTheLastWord() {
        List<String> sent = new ArrayList<>();
        ReflectionHelpers.setField(ime, "mStartedInputConnection",
                new InputConnectionWrapper(ime.getCurrentInputConnection(), false) {
            @Override public boolean performEditorAction(int action) { return sent.add("action " + action); }
        });
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        info.imeOptions = EditorInfo.IME_ACTION_SEND;
        ime.onStartInputView(info, false);
        nearWhat(.05f);
        ime.enter();
        assertEquals("wvag", editor.getText().toString());
        assertEquals(List.of("action " + EditorInfo.IME_ACTION_SEND), sent);
    }

    @Test public void enterInASingleLineFieldDoesNotCorrect() {
        info.inputType = InputType.TYPE_CLASS_TEXT;
        info.imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION;
        ime.onStartInputView(info, false);
        typeKeys("wvag");
        ime.enter();
        assertEquals("wvag", editor.getText().toString());
    }

    @Test public void enterInAPasswordFieldDoesNotCorrect() {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        info.imeOptions = EditorInfo.IME_ACTION_NONE;
        ime.onStartInputView(info, false);
        typeKeys("wvag");
        ime.enter();
        assertEquals("wvag\n", editor.getText().toString());
    }

    @Test public void backspaceRepeatStopsOnCancel() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            List<KeyEvent> sent = new ArrayList<>();
            ReflectionHelpers.setField(ime, "mStartedInputConnection", counting(info, sent));
            View erase = find(keyboard, ime.getString(R.string.backspace));
            touchAt(erase, MotionEvent.ACTION_DOWN, 10, 15);
            touchAt(erase, MotionEvent.ACTION_CANCEL, 10, 15);
            holdFor(700);
            assertEquals(0, countKey(sent, KeyEvent.KEYCODE_DEL));
        }
    }

    @Test public void backspaceRepeatSurvivesSlideOutAndBack() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            List<KeyEvent> sent = new ArrayList<>();
            ReflectionHelpers.setField(ime, "mStartedInputConnection", counting(info, sent));
            View erase = find(keyboard, ime.getString(R.string.backspace));
            touchAt(erase, MotionEvent.ACTION_DOWN, 10, 15);
            holdFor(700);
            assertTrue("repeat should delete while held", countKey(sent, KeyEvent.KEYCODE_DEL) >= 3);
            // Sliding off the key in any direction cancels the press and the repeat.
            touchAt(erase, MotionEvent.ACTION_MOVE, 10, -100);
            sent.clear();
            holdFor(600);
            assertEquals(0, countKey(sent, KeyEvent.KEYCODE_DEL));
            // Coming back onto the key re-arms the repeat.
            touchAt(erase, MotionEvent.ACTION_MOVE, 10, 15);
            holdFor(400);
            assertTrue("repeat should resume on re-entry", countKey(sent, KeyEvent.KEYCODE_DEL) >= 1);
            touchAt(erase, MotionEvent.ACTION_UP, 10, 15);
        }
    }

    @Test public void slidingOffALetterKeyCancelsIt() {
        View button = find(keyboard, "ä");
        touch(button, MotionEvent.ACTION_DOWN, 12);
        touchAt(button, MotionEvent.ACTION_MOVE, 300, 15);
        touchAt(button, MotionEvent.ACTION_UP, 300, 15);
        assertEquals("", editor.getText().toString());
    }

    @Test public void shortDragWithoutACursorStepStillTypesSpace() {
        View space = find(keyboard, ime.getString(R.string.space));
        touchAt(space, MotionEvent.ACTION_DOWN, 40, 15);
        touchAt(space, MotionEvent.ACTION_MOVE, 52, 15);
        touchAt(space, MotionEvent.ACTION_UP, 52, 15);
        assertEquals(" ", editor.getText().toString());
    }

    @Test public void spaceDragNeedsSlopThenTicksPerStep() throws Exception {
        View space = find(keyboard, ime.getString(R.string.space));
        List<KeyEvent> sent = new ArrayList<>();
        ReflectionHelpers.setField(ime, "mStartedInputConnection", counting(info, sent));
        typeKeys("abc");
        // Below the touch slop the gesture stays a tap and commits a space.
        touchAt(space, MotionEvent.ACTION_DOWN, 40, 15);
        touchAt(space, MotionEvent.ACTION_MOVE, 44, 15);
        touchAt(space, MotionEvent.ACTION_UP, 44, 15);
        assertEquals("abc ", editor.getText().toString());
        // A drag past the slop moves the cursor in steps instead of typing spaces.
        editor.setSelection(1);
        touchAt(space, MotionEvent.ACTION_DOWN, 40, 15);
        touchAt(space, MotionEvent.ACTION_MOVE, 90, 15);
        touchAt(space, MotionEvent.ACTION_UP, 90, 15);
        assertEquals("abc ", editor.getText().toString());
        assertEquals(3, countKey(sent, KeyEvent.KEYCODE_DPAD_RIGHT));
    }

    @Test public void longPressShiftLocksCaps() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            View shift = find(keyboard, ime.getString(R.string.shift));
            touchAt(shift, MotionEvent.ACTION_DOWN, 12, 15);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600));
            touchAt(shift, MotionEvent.ACTION_UP, 12, 15);
            assertTrue(keyboard.uppercase());
            assertEquals(Boolean.TRUE, ReflectionHelpers.getField(keyboard, "locked"));
            assertEquals("A", ((TextView) find(keyboard, "A")).getText().toString());
            // A single tap releases caps lock again.
            tap(ime.getString(R.string.caps));
            assertFalse(keyboard.uppercase());
            assertEquals(Boolean.FALSE, ReflectionHelpers.getField(keyboard, "locked"));
        }
    }

    @Test public void doubleTapShiftStillLocksCaps() {
        tap(ime.getString(R.string.shift));
        tap(ime.getString(R.string.shift));
        assertTrue(keyboard.uppercase());
        assertEquals(Boolean.TRUE, ReflectionHelpers.getField(keyboard, "locked"));
        // While locked the shift key announces itself as caps lock.
        tap(ime.getString(R.string.caps));
        assertFalse(keyboard.uppercase());
        assertEquals(Boolean.FALSE, ReflectionHelpers.getField(keyboard, "locked"));
    }

    private void layOut(View board, int width) {
        board.measure(makeMeasureSpec(width, EXACTLY), makeMeasureSpec(0, UNSPECIFIED));
        board.layout(0, 0, width, board.getMeasuredHeight());
    }

    private void slide(View from, View to, String expected) {
        layOut(keyboard, 320);
        float start = from.getWidth() / 2f;
        float end = (to.getLeft() + to.getRight()) / 2f - from.getLeft();
        touchAt(from, MotionEvent.ACTION_DOWN, start, 15);
        touchAt(from, MotionEvent.ACTION_MOVE, end, 15);
        touchAt(from, MotionEvent.ACTION_UP, end, 15);
        assertEquals(expected, editor.getText().toString());
    }

    @Test public void slidingBetweenKeysSelectsTheKeyUnderTheFinger() {
        View a = find(keyboard, "a");
        View s = find(keyboard, "s");
        slide(a, s, "s");
        // Lifting the finger must not send a second tap after the slide tick.
        assertEquals(android.view.HapticFeedbackConstants.CLOCK_TICK,
                shadowOf(s).lastHapticFeedbackPerformed());
        slide(s, a, "sa");
    }

    @Test public void slidingAcrossAndBackKeepsTheFirstKey() {
        layOut(keyboard, 320);
        View a = find(keyboard, "a");
        View s = find(keyboard, "s");
        float start = a.getWidth() / 2f;
        float end = (s.getLeft() + s.getRight()) / 2f - a.getLeft();
        touchAt(a, MotionEvent.ACTION_DOWN, start, 15);
        touchAt(a, MotionEvent.ACTION_MOVE, end, 15);
        touchAt(a, MotionEvent.ACTION_MOVE, start, 15);
        touchAt(a, MotionEvent.ACTION_UP, start, 15);
        assertEquals("a", editor.getText().toString());
    }

    @Test public void slidingFromBackspaceToNeighbourTypesThatKey() {
        typeKeys("abc");
        View erase = find(keyboard, ime.getString(R.string.backspace));
        View tick = find(keyboard, "'");
        slide(erase, tick, "abc'");
    }

    @Test public void slidingOntoEnterOrBackspaceRequiresADeliberatePress() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            // An unspecified action routes the enter key through key events, so the
            // recording connection can observe whether the action fires.
            info.imeOptions = EditorInfo.IME_ACTION_UNSPECIFIED;
            ime.onStartInputView(info, true);
            List<KeyEvent> sent = new ArrayList<>();
            ReflectionHelpers.setField(ime, "mStartedInputConnection", counting(info, sent));
            typeKeys("abc");
            layOut(keyboard, 320);
            // The period slides onto Enter: the gesture must cancel, not trigger the action.
            View period = find(keyboard, ".");
            View enter = find(keyboard, ime.getString(R.string.enter));
            float ontoEnter = (enter.getLeft() + enter.getRight()) / 2f - period.getLeft();
            touchAt(period, MotionEvent.ACTION_DOWN, period.getWidth() / 2f, 15);
            touchAt(period, MotionEvent.ACTION_MOVE, ontoEnter, 15);
            touchAt(period, MotionEvent.ACTION_UP, ontoEnter, 15);
            assertEquals("abc", editor.getText().toString());
            assertEquals(0, countKey(sent, KeyEvent.KEYCODE_ENTER));
            // A letter that slides onto backspace must not delete, even held long enough
            // for the transferred repeat to fire.
            View m = find(keyboard, "m");
            View erase = find(keyboard, ime.getString(R.string.backspace));
            float ontoErase = (erase.getLeft() + erase.getRight()) / 2f - m.getLeft();
            touchAt(m, MotionEvent.ACTION_DOWN, m.getWidth() / 2f, 15);
            touchAt(m, MotionEvent.ACTION_MOVE, ontoErase, 15);
            holdFor(700);
            touchAt(m, MotionEvent.ACTION_UP, ontoErase, 15);
            assertEquals("abc", editor.getText().toString());
            assertEquals(0, countKey(sent, KeyEvent.KEYCODE_DEL));
            // A deliberate press still runs the control. (The unattached editor drops the
            // Delete key event, so the effect is checked through the counting connection.)
            sent.clear();
            touchAt(erase, MotionEvent.ACTION_DOWN, erase.getWidth() / 2f, 15);
            touchAt(erase, MotionEvent.ACTION_UP, erase.getWidth() / 2f, 15);
            assertEquals(1, countKey(sent, KeyEvent.KEYCODE_DEL));
        }
    }

    @Test public void consumedGesturesDoNotTransfer() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            List<KeyEvent> sent = new ArrayList<>();
            ReflectionHelpers.setField(ime, "mStartedInputConnection", counting(info, sent));
            typeKeys("abcd");
            layOut(keyboard, 320);
            // A held backspace that already deleted is spent: sliding onto a letter
            // must not type an extra character on release.
            View erase = find(keyboard, ime.getString(R.string.backspace));
            View tick = find(keyboard, "'");
            touchAt(erase, MotionEvent.ACTION_DOWN, erase.getWidth() / 2f, 15);
            holdFor(700);
            long deleted = countKey(sent, KeyEvent.KEYCODE_DEL);
            assertTrue("repeat should have deleted", deleted >= 1);
            touchAt(erase, MotionEvent.ACTION_MOVE, (tick.getLeft() + tick.getRight()) / 2f - erase.getLeft(), 15);
            touchAt(erase, MotionEvent.ACTION_UP, (tick.getLeft() + tick.getRight()) / 2f - erase.getLeft(), 15);
            assertEquals("abcd", editor.getText().toString());
            assertEquals(deleted, countKey(sent, KeyEvent.KEYCODE_DEL));
            // A long press that locked caps is spent too: no letter after it.
            View shift = find(keyboard, ime.getString(R.string.shift));
            View y = find(keyboard, "y");
            touchAt(shift, MotionEvent.ACTION_DOWN, shift.getWidth() / 2f, 15);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600));
            assertTrue(keyboard.uppercase());
            touchAt(shift, MotionEvent.ACTION_MOVE, (y.getLeft() + y.getRight()) / 2f - shift.getLeft(), 15);
            touchAt(shift, MotionEvent.ACTION_UP, (y.getLeft() + y.getRight()) / 2f - shift.getLeft(), 15);
            assertEquals("abcd", editor.getText().toString());
            assertTrue(keyboard.uppercase());
        }
    }

    @Test public void cancellingAfterTransferTypesNothing() {
        layOut(keyboard, 320);
        View a = find(keyboard, "a");
        View s = find(keyboard, "s");
        float end = (s.getLeft() + s.getRight()) / 2f - a.getLeft();
        touchAt(a, MotionEvent.ACTION_DOWN, a.getWidth() / 2f, 15);
        touchAt(a, MotionEvent.ACTION_MOVE, end, 15);
        touchAt(a, MotionEvent.ACTION_CANCEL, end, 15);
        assertEquals("", editor.getText().toString());
    }

    @Test public void shiftChordStillWorks() {
        layOut(keyboard, 320);
        View shift = find(keyboard, ime.getString(R.string.shift));
        View a = find(keyboard, "a");
        touchAt(shift, MotionEvent.ACTION_DOWN, 12, 15);
        touchAt(a, MotionEvent.ACTION_DOWN, 12, 15);
        touchAt(a, MotionEvent.ACTION_UP, 12, 15);
        touchAt(shift, MotionEvent.ACTION_UP, 12, 15);
        assertEquals("A", editor.getText().toString());
        assertFalse(keyboard.uppercase());
    }

    private void slideFromShift(View target, int action) {
        View shift = ReflectionHelpers.getField(keyboard, "shiftKey");
        float x = action == MotionEvent.ACTION_DOWN ? 12 : (target.getLeft() + target.getRight()) / 2f - shift.getLeft();
        touchAt(shift, action, x, 15);
    }

    @Test public void slidingFromShiftToALetterTypesACapital() {
        layOut(keyboard, 320);
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            typeKeys("ab ");
            assertFalse(keyboard.uppercase());
            View y = letter("y");
            slideFromShift(y, MotionEvent.ACTION_DOWN);
            // Shift turns on as the finger reaches the letter, not on the press.
            assertFalse(keyboard.uppercase());
            slideFromShift(y, MotionEvent.ACTION_MOVE);
            assertTrue(keyboard.uppercase());
            assertEquals("Y", ((TextView) y).getText().toString());
            slideFromShift(y, MotionEvent.ACTION_UP);
            assertEquals("ab Y", editor.getText().toString());
            // One capital: the next letter is small again, and Shift does not stay locked.
            assertFalse(keyboard.uppercase());
            tap("z");
            assertEquals("ab Yz", editor.getText().toString());
            // Sliding on to a control still cancels the press without turning Shift on.
            View erase = find(keyboard, ime.getString(R.string.backspace));
            slideFromShift(erase, MotionEvent.ACTION_DOWN);
            slideFromShift(erase, MotionEvent.ACTION_MOVE);
            slideFromShift(erase, MotionEvent.ACTION_UP);
            assertEquals("ab Yz", editor.getText().toString());
            assertFalse(keyboard.uppercase());
        }
    }

    @Test public void aShiftSlideBackToShiftTypesNothing() {
        layOut(keyboard, 320);
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            typeKeys("ab ");
            View y = letter("y");
            View shift = shiftKey();
            slideFromShift(y, MotionEvent.ACTION_DOWN);
            slideFromShift(y, MotionEvent.ACTION_MOVE);
            // Coming back to Shift cancels the letter. Lifting there is a tap on Shift, which stays on.
            slideFromShift(shift, MotionEvent.ACTION_MOVE);
            slideFromShift(shift, MotionEvent.ACTION_UP);
            assertEquals("ab ", editor.getText().toString());
            assertTrue(keyboard.uppercase());
            assertEquals("Y", ((TextView) y).getText().toString());
            // The next letter takes that one capital.
            assertEquals("ab Z", typeByKey('z'));
            assertFalse(keyboard.uppercase());
            // A tap on Shift after a slide back turns it off without typing.
            slideFromShift(y, MotionEvent.ACTION_DOWN);
            slideFromShift(y, MotionEvent.ACTION_MOVE);
            slideFromShift(shift, MotionEvent.ACTION_MOVE);
            slideFromShift(shift, MotionEvent.ACTION_UP);
            assertTrue(keyboard.uppercase());
            tap(ime.getString(R.string.shift));
            assertFalse(keyboard.uppercase());
            assertEquals("ab Z", editor.getText().toString());
        }
    }

    // A letter key whatever its case, so a test can type after a gesture whose Shift state is in question.
    private View letterInEitherCase(char c) {
        for (int row = 2; row <= 4; row++) {
            View key = find(keyboard.getChildAt(row), String.valueOf(c));
            if (key == null) key = find(keyboard.getChildAt(row), String.valueOf(Character.toUpperCase(c)));
            if (key != null) return key;
        }
        throw new AssertionError("Missing letter " + c);
    }

    private String typeByKey(char c) {
        View key = letterInEitherCase(c);
        touchAt(key, MotionEvent.ACTION_DOWN, key.getWidth() / 2f, key.getHeight() / 2f);
        touchAt(key, MotionEvent.ACTION_UP, key.getWidth() / 2f, key.getHeight() / 2f);
        return editor.getText().toString();
    }

    private View shiftKey() { return ReflectionHelpers.getField(keyboard, "shiftKey"); }

    @Test public void aCancelledShiftSlideLeavesShiftAsItWas() {
        layOut(keyboard, 320);
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            typeKeys("ab ");
            View y = letter("y");
            slideFromShift(y, MotionEvent.ACTION_DOWN);
            slideFromShift(y, MotionEvent.ACTION_MOVE);
            assertTrue(keyboard.uppercase());
            // The system cancels the touch. No letter is inserted and Shift is back where it was.
            slideFromShift(y, MotionEvent.ACTION_CANCEL);
            assertFalse(keyboard.uppercase());
            assertEquals("y", ((TextView) y).getText().toString());
            assertEquals("ab z", typeByKey('z'));
            assertFalse(keyboard.uppercase());
            // The cursor can still drive Shift afterwards.
            keyboard.followCursor(true);
            assertTrue(keyboard.uppercase());
            keyboard.followCursor(false);
            assertFalse(keyboard.uppercase());
        }
    }

    @Test public void aShiftSlideReleasedOffTheKeysOrOnEraseIsCancelled() {
        layOut(keyboard, 320);
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            typeKeys("ab ");
            View y = letter("y");
            View shift = shiftKey();
            // Released above the row: the letter was no longer pressed.
            slideFromShift(y, MotionEvent.ACTION_DOWN);
            slideFromShift(y, MotionEvent.ACTION_MOVE);
            touchAt(shift, MotionEvent.ACTION_MOVE, (y.getLeft() + y.getRight()) / 2f - shift.getLeft(), -100);
            touchAt(shift, MotionEvent.ACTION_UP, (y.getLeft() + y.getRight()) / 2f - shift.getLeft(), -100);
            assertFalse(keyboard.uppercase());
            assertEquals("ab z", typeByKey('z'));
            // Released on Backspace, which takes a deliberate press of its own.
            View erase = find(keyboard, ime.getString(R.string.backspace));
            slideFromShift(y, MotionEvent.ACTION_DOWN);
            slideFromShift(y, MotionEvent.ACTION_MOVE);
            slideFromShift(erase, MotionEvent.ACTION_MOVE);
            slideFromShift(erase, MotionEvent.ACTION_UP);
            assertFalse(keyboard.uppercase());
            assertEquals("ab z", editor.getText().toString());
            assertEquals("ab zz", typeByKey('z'));
        }
    }

    @Test public void aCancelledShiftSlideKeepsTheShiftThatWasAlreadyOn() {
        layOut(keyboard, 320);
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            typeKeys("ab ");
            View y = letter("y");
            // Sentence capitals from the editor, then a slide that is cancelled.
            keyboard.followCursor(true);
            slideFromShift(y, MotionEvent.ACTION_DOWN);
            slideFromShift(y, MotionEvent.ACTION_MOVE);
            slideFromShift(y, MotionEvent.ACTION_CANCEL);
            assertTrue(keyboard.uppercase());
            assertEquals("ab Z", typeByKey('z'));
            assertFalse(keyboard.uppercase());
            // Caps Lock is not consumed by a cancelled slide either.
            tap(ime.getString(R.string.shift));
            tap(ime.getString(R.string.shift));
            assertTrue(keyboard.uppercase());
            slideFromShift(letter("Y"), MotionEvent.ACTION_DOWN);
            slideFromShift(letter("Y"), MotionEvent.ACTION_MOVE);
            slideFromShift(letter("Y"), MotionEvent.ACTION_CANCEL);
            assertEquals("ab ZZ", typeByKey('z'));
            assertTrue(keyboard.uppercase());
        }
    }

    @Test public void anotherKeyDuringAnAbandonedShiftSlideTypesSmall() {
        layOut(keyboard, 320);
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            typeKeys("ab ");
            View y = letter("y");
            View shift = shiftKey();
            slideFromShift(y, MotionEvent.ACTION_DOWN);
            slideFromShift(y, MotionEvent.ACTION_MOVE);
            // The finger leaves the row, so y is no longer pressed, and another finger types.
            touchAt(shift, MotionEvent.ACTION_MOVE, (y.getLeft() + y.getRight()) / 2f - shift.getLeft(), -100);
            assertEquals("ab a", typeByKey('a'));
            touchAt(shift, MotionEvent.ACTION_UP, (y.getLeft() + y.getRight()) / 2f - shift.getLeft(), -100);
            assertFalse(keyboard.uppercase());
            assertEquals("ab az", typeByKey('z'));
        }
    }

    @Test public void slidingFromShiftKeepsCapsLock() {
        layOut(keyboard, 320);
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            typeKeys("ab ");
            tap(ime.getString(R.string.shift));
            tap(ime.getString(R.string.shift));
            assertTrue(keyboard.uppercase());
            View y = letter("Y");
            slideFromShift(y, MotionEvent.ACTION_DOWN);
            slideFromShift(y, MotionEvent.ACTION_MOVE);
            slideFromShift(y, MotionEvent.ACTION_UP);
            assertEquals("ab Y", editor.getText().toString());
            // Caps Lock is not a one-shot Shift: it survives the letter.
            assertTrue(keyboard.uppercase());
            tap("Z");
            assertEquals("ab YZ", editor.getText().toString());
        }
    }

    @Test public void slideOffHorizontallyCancelsPress() {
        View button = find(keyboard, "ä");
        touch(button, MotionEvent.ACTION_DOWN, 12);
        // Slide far to the right, beyond the key's width
        touch(button, MotionEvent.ACTION_MOVE, 5000);
        touch(button, MotionEvent.ACTION_UP, 5000);
        assertEquals("", editor.getText().toString());
    }

    @Test public void slideOffVerticallyCancelsPress() {
        View button = find(keyboard, "ä");
        MotionEvent down = MotionEvent.obtain(10, 10, MotionEvent.ACTION_DOWN, 12, 15, 0);
        button.dispatchTouchEvent(down);
        down.recycle();
        // Slide far below the key
        MotionEvent move = MotionEvent.obtain(20, 20, MotionEvent.ACTION_MOVE, 12, 5000, 0);
        button.dispatchTouchEvent(move);
        move.recycle();
        MotionEvent up = MotionEvent.obtain(30, 30, MotionEvent.ACTION_UP, 12, 5000, 0);
        button.dispatchTouchEvent(up);
        up.recycle();
        assertEquals("", editor.getText().toString());
    }

    @Test public void applyHeightRecalculatesForDifferentScreenHeights() throws Exception {
        // The class-level @Config sets h=800dp. Measure the keyboard at that height.
        render(keyboard, 360, 0, "height-tall-screen");
        int tallHeight = keyboard.getHeight();
        assertTrue("Keyboard should have a positive height", tallHeight > 0);

        // Change the screen height in resources to a short screen (landscape-like).
        // This simulates what happens when the device rotates or unfolds.
        android.content.res.Configuration config =
                new android.content.res.Configuration(keyboard.getResources().getConfiguration());
        config.screenHeightDp = 400;
        keyboard.getResources().updateConfiguration(config,
                keyboard.getResources().getDisplayMetrics());
        assertEquals("Resources should reflect the new screen height", 400,
                keyboard.getResources().getConfiguration().screenHeightDp);

        // Re-apply the same saved height percentage (unchanged) and re-measure.
        keyboard.applyHeight(100);
        render(keyboard, 360, 0, "height-short-screen");
        int shortHeight = keyboard.getHeight();
        assertTrue("Keyboard should have a positive height on short screen", shortHeight > 0);

        // At h=800dp: letters=54dp rows. At h=400dp: letters=35dp rows.
        // The total keyboard height must shrink noticeably on the shorter screen.
        assertTrue("Keyboard height should shrink on a shorter screen: tall=" + tallHeight
                        + " short=" + shortHeight,
                shortHeight < tallHeight);
    }

    private void fingers(int action, View... keys) {
        var ids = new MotionEvent.PointerProperties[keys.length];
        var points = new MotionEvent.PointerCoords[keys.length];
        for (int i = 0; i < keys.length; i++) {
            ids[i] = new MotionEvent.PointerProperties();
            ids[i].id = i;
            points[i] = new MotionEvent.PointerCoords();
            View row = (View) keys[i].getParent();
            points[i].x = row.getLeft() + keys[i].getLeft() + keys[i].getWidth() / 2f;
            points[i].y = row.getTop() + keys[i].getTop() + keys[i].getHeight() / 2f;
        }
        MotionEvent event = MotionEvent.obtain(10, 10, action, keys.length, ids, points,
                0, 0, 1, 1, 0, 0, 0, 0);
        keyboard.dispatchTouchEvent(event);
        event.recycle();
    }

    // The second key is released first.
    private void overlap(String first, String second) {
        View a = find(keyboard, first), b = find(keyboard, second);
        fingers(MotionEvent.ACTION_DOWN, a);
        fingers(MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, a, b);
        fingers(MotionEvent.ACTION_POINTER_UP | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT, a, b);
        fingers(MotionEvent.ACTION_UP, a);
    }

    @Test public void overlappingNumberPadPunctuationStillTypes() throws Exception {
        info.inputType = InputType.TYPE_CLASS_PHONE;
        ime.onStartInputView(info, false);
        layOut(keyboard, 320);
        overlap("+", "4");
        assertEquals("+4", editor.getText().toString());
    }

    @Test public void overlappingTouchesKeepTheirOrder() throws Exception {
        render(keyboard, 360, 0, "rollover");
        overlap("s", "o"); // different rows
        overlap("e", "r"); // same row
        overlap("Soorsi", "z");
        overlap(ime.getString(R.string.shift), "a");
        assertEquals("soer zA", editor.getText().toString());
        assertFalse(keyboard.uppercase());
        overlap("?123", "b");
        assertNotNull(find(keyboard, "ABC"));
        assertEquals("soer zAb", editor.getText().toString());
    }

    @Test public void phonePreviewAndSetup() throws Exception {
        keyboard.suggest(new String[]{"Soorsi","Lozärn","Sursee"});
        for (KeyTheme theme : KeyTheme.values()) {
            keyboard.applyTheme(theme);
            render(keyboard,360,0, theme.name());
        }
        keyboard.applyTheme(KeyTheme.MEMPHIS);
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
            assertNull(find(content, ime.getString(R.string.split_hint)));
            ((EditText) content.findViewById(R.id.spelling)).setText("Soorsisch");
            find(content, ime.getString(R.string.add)).performClick();
            assertTrue(new Preferences(ime).words().contains("Soorsisch"));
        }
    }

    @Test public void splitFollowsActualWidthAndSpacebarCrossesTheGap() throws Exception {
        layOut(keyboard, 599);
        ViewGroup bottom = (ViewGroup) keyboard.getChildAt(5);
        assertEquals(6, bottom.getChildCount());
        View space = find(keyboard, ime.getString(R.string.space));
        tap(ime.getString(R.string.shift));
        for (int width : new int[]{600, 780, 1400}) {
            layOut(keyboard, width);
            assertTrue(keyboard.uppercase());
            View g = letter("G"), h = letter("H");
            assertTrue(h.getLeft() - g.getRight() >= 48);
            for (int i = 1; i <= 4; i++) {
                ViewGroup row = (ViewGroup) keyboard.getChildAt(i);
                assertEquals(g.getRight(), row.getChildAt(4).getRight(), 2);
                assertEquals(h.getLeft(), row.getChildAt(5).getLeft(), 2);
            }
            // One bar reaches from the comma to the full stop. The keys around it keep
            // the places they had beside two separate bars.
            assertEquals(find(keyboard, ",").getRight(), space.getLeft());
            assertEquals(find(keyboard, ".").getLeft(), space.getRight());
            float half = g.getRight();
            assertEquals(half * 3.8f / 8.2f, space.getLeft(), 2);
            assertEquals(h.getLeft() + half * 3.4f / 6.2f, space.getRight(), 2);
            assertEquals(((View) h.getParent()).getWidth(), bottom.getChildAt(5).getRight(), 2);
        }
        fingers(MotionEvent.ACTION_DOWN, letter("A"));
        fingers(MotionEvent.ACTION_UP, letter("A"));
        tapSpace(.5f);
        fingers(MotionEvent.ACTION_DOWN, letter("p"));
        fingers(MotionEvent.ACTION_UP, letter("p"));
        tapSpace(.04f);
        assertEquals("A p ", editor.getText().toString());
        tap("?123");
        render(keyboard, 780, 0, "split-symbols");
        tap("=<");
        render(keyboard, 780, 0, "split-more");
        layOut(keyboard, 380);
        assertNotNull(find(keyboard, "123"));
        tap("ABC");
        layOut(keyboard, 380);
        assertEquals(letter("t").getRight(), letter("z").getLeft());
        info.inputType = InputType.TYPE_CLASS_NUMBER;
        ime.onStartInputView(info, false);
        render(keyboard, 780, 0, "split-number");
        tap("7"); tap("0");
        assertEquals("A p 70", editor.getText().toString());
    }

    private void tapSpace(float at) {
        View space = find(keyboard, ime.getString(R.string.space));
        float x = space.getLeft() + space.getWidth() * at, y = rowCentre(space);
        touchAt(keyboard, MotionEvent.ACTION_DOWN, x, y);
        touchAt(keyboard, MotionEvent.ACTION_UP, x, y);
    }

    @Test public void bothThumbsCanUseTheWideSpacebar() {
        layOut(keyboard, 780);
        View space = find(keyboard, ime.getString(R.string.space));
        float y = rowCentre(space), left = space.getLeft() + 30, right = space.getRight() - 30;
        // The second thumb lands before the first lifts. That is two taps, and after a
        // word it is the same full stop as tapping one thumb twice.
        tap("a");
        touchAt(keyboard, MotionEvent.ACTION_DOWN, left, y);
        twoThumbs(MotionEvent.ACTION_POINTER_DOWN, left, right, y);
        assertEquals("a ", editor.getText().toString());
        thumbs(MotionEvent.ACTION_POINTER_UP, 0, y, new int[]{0, 1}, left, right);
        thumbs(MotionEvent.ACTION_MOVE, 0, y, new int[]{1}, right);
        thumbs(MotionEvent.ACTION_UP, 0, y, new int[]{1}, right);
        assertEquals("a. ", editor.getText().toString());

        // Lifting the older thumb last types nothing more and never drags the cursor.
        List<Integer> keys = recordKeys(ime.getCurrentInputConnection());
        editor.setText("");
        holdFor(600);
        touchAt(keyboard, MotionEvent.ACTION_DOWN, left, y);
        twoThumbs(MotionEvent.ACTION_POINTER_DOWN, left, right, y);
        holdFor(600);
        twoThumbs(MotionEvent.ACTION_POINTER_UP, left, right, y);
        touchAt(keyboard, MotionEvent.ACTION_MOVE, left, y);
        touchAt(keyboard, MotionEvent.ACTION_UP, left, y);
        assertEquals("  ", editor.getText().toString());
        assertTrue(keys.isEmpty());
        assertFalse(space.isPressed());
        assertFalse((boolean) ReflectionHelpers.getField(ime, "movingCursor"));
    }

    @Test public void wideSpacebarSurvivesLayerChangesCancelsAndRestarts() {
        tap("?123");
        layOut(keyboard, 780);
        View space = find(keyboard, ime.getString(R.string.space));
        float y = rowCentre(space), left = space.getLeft() + 30, right = space.getRight() - 30;
        int[] both = {0, 1};
        // A space on the symbol page returns to the letters while the other thumb is down.
        touchAt(keyboard, MotionEvent.ACTION_DOWN, left, y);
        twoThumbs(MotionEvent.ACTION_POINTER_DOWN, left, right, y);
        twoThumbs(MotionEvent.ACTION_POINTER_UP, left, right, y);
        layOut(keyboard, 780);
        touchAt(keyboard, MotionEvent.ACTION_MOVE, left + 60, y);
        touchAt(keyboard, MotionEvent.ACTION_UP, left + 60, y);
        assertEquals(" ", editor.getText().toString());
        assertNotNull(letter("g"));

        // A cancelled or restarted gesture leaves nothing behind for the next tap.
        editor.setText("");
        holdFor(600);
        touchAt(keyboard, MotionEvent.ACTION_DOWN, left, y);
        touchAt(keyboard, MotionEvent.ACTION_CANCEL, left, y);
        touchAt(keyboard, MotionEvent.ACTION_DOWN, left, y);
        ime.onStartInputView(info, false);
        thumbs(MotionEvent.ACTION_POINTER_DOWN, 1, y, both, left, right);
        assertEquals("", editor.getText().toString());
        thumbs(MotionEvent.ACTION_POINTER_UP, 0, y, both, left, right);
        thumbs(MotionEvent.ACTION_UP, 0, y, new int[]{1}, right);
        assertEquals(" ", editor.getText().toString());
        // The next finger reuses id 0.
        holdFor(600);
        tapSpace(.5f);
        assertEquals("  ", editor.getText().toString());
        assertFalse(find(keyboard, ime.getString(R.string.space)).isPressed());
    }

    @Test public void secondThumbTakesOverASpacebarDrag() {
        layOut(keyboard, 780);
        editor.setText("Ech bi z Soorsi");
        editor.setSelection(8);
        List<Integer> keys = recordKeys(ime.getCurrentInputConnection());
        View space = find(keyboard, ime.getString(R.string.space));
        float y = rowCentre(space), left = space.getLeft() + 60, right = space.getRight() - 60;
        touchAt(keyboard, MotionEvent.ACTION_DOWN, left, y);
        touchAt(keyboard, MotionEvent.ACTION_MOVE, left + 29, y);
        int moved = keys.size();
        assertTrue(moved > 0);
        twoThumbs(MotionEvent.ACTION_POINTER_DOWN, left + 29, right, y);
        assertFalse((boolean) ReflectionHelpers.getField(ime, "movingCursor"));
        // Only the newer thumb steers, so the distance between them is never a jump.
        twoThumbs(MotionEvent.ACTION_MOVE, left + 45, right - 29, y);
        assertEquals(2 * moved, keys.size());
        assertEquals(KeyEvent.KEYCODE_DPAD_LEFT, (int) keys.get(keys.size() - 1));
        twoThumbs(MotionEvent.ACTION_POINTER_UP, left + 45, right - 29, y);
        touchAt(keyboard, MotionEvent.ACTION_MOVE, left + 90, y);
        touchAt(keyboard, MotionEvent.ACTION_UP, left + 90, y);
        assertEquals(2 * moved, keys.size());
        assertEquals("Ech bi z Soorsi", editor.getText().toString());
    }

    // Coordinates are relative to the inner edge of the actual key, including side spacing.
    private float insideGap(View key, int offset) {
        View row = (View) key.getParent();
        return row.getLeft() + (offset < 0 ? key.getLeft() : key.getRight()) + offset;
    }

    private float rowCentre(View key) {
        View row = (View) key.getParent();
        return row.getTop() + row.getHeight() / 2f;
    }

    private void gapTap(String beside, int offset) {
        View key = find(keyboard, beside);
        float x = insideGap(key, offset), y = rowCentre(key);
        touchAt(keyboard, MotionEvent.ACTION_DOWN, x, y);
        touchAt(keyboard, MotionEvent.ACTION_UP, x, y);
    }

    @Test public void splitEdgesContinueTheRowUnderEitherThumb() {
        layOut(keyboard, 780);
        gapTap("h", -22);
        gapTap("g", 26);
        gapTap("t", 24);
        gapTap("z", -22);
        gapTap("b", -22);
        gapTap("v", 22);
        gapTap("6", -24);
        gapTap("5", 24);
        tap(ime.getString(R.string.shift));
        gapTap("H", -2);
        gapTap("g", 2);
        assertEquals("ghztvb56Gh", editor.getText().toString());
        assertFalse(keyboard.uppercase());
        gapTap("g", 85);
        gapTap("h", -85);
        assertEquals("ghztvb56Gh", editor.getText().toString());
        View pad = find(keyboard, ime.getString(R.string.trackpad));
        View space = find(keyboard, ime.getString(R.string.space));
        assertEquals(((View) space.getParent()).getTop(), pad.getBottom());
        tapSpace(.5f);
        assertEquals("ghztvb56Gh ", editor.getText().toString());
    }

    @Test public void splitCopiesUseTheSameDialectSuggestionsAsRegularKeys() {
        layOut(keyboard, 780);
        gapTap("h", -20);
        tap("r"); tap("u"); tap("e");
        gapTap("t", 20);
        tap("i");
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals("gruezi", editor.getText().toString());
        assertEquals("grüezi", firstSuggestion());
        tap("grüezi");
        assertEquals("grüezi ", editor.getText().toString());
    }

    @Test public void splitEdgeTargetsFollowTheLayerAndNeverMirrorActions() {
        tap("?123");
        layOut(keyboard, 780);
        gapTap("ê", 12);
        gapTap("î", -12);
        tap("=<");
        layOut(keyboard, 780);
        gapTap("π", -12);
        gapTap("√", 12);
        info.inputType = InputType.TYPE_CLASS_NUMBER;
        ime.onStartInputView(info, false);
        layOut(keyboard, 780);
        gapTap("+", -32);
        gapTap("3", 32);
        gapTap(":", 24);
        gapTap(ime.getString(R.string.choose), -24);
        assertEquals("îê√π3+", editor.getText().toString());
    }

    // The split waits until the custom spacing still leaves 40 dp per key in the
    // wider half of an 11-key row beside the minimum gap.
    @Test public void splitWaitsUntilSpacingLeavesRoomForTheKeys() {
        Preferences prefs = new Preferences(ime);
        prefs.setSize(Size.LEFT, 64);
        prefs.setSize(Size.RIGHT, 64);
        shadowOf(Looper.getMainLooper()).idle();
        layOut(keyboard, 600);
        assertFalse(keyboard.split());
        layOut(keyboard, 780);
        assertTrue(keyboard.split());
        // With the default spacing, 600 dp still splits.
        prefs.setSize(Size.LEFT, 2);
        prefs.setSize(Size.RIGHT, 2);
        shadowOf(Looper.getMainLooper()).idle();
        layOut(keyboard, 600);
        assertTrue(keyboard.split());
    }

    @Test public void splitGapKeepsCentreClearWithAsymmetricInsetsAndCancelsOnFold() throws Exception {
        Preferences prefs = new Preferences(ime);
        prefs.setSize(Size.LEFT, 60);
        prefs.setSize(Size.RIGHT, 4);
        shadowOf(Looper.getMainLooper()).idle();
        render(keyboard, 600, 0, "split-tight");
        gapTap("g", 12);
        gapTap("h", -12);
        gapTap("g", 24);
        View h = letter("h");
        float x = insideGap(h, -10), y = rowCentre(h);
        touchAt(keyboard, MotionEvent.ACTION_DOWN, x, y);
        layOut(keyboard, 599);
        touchAt(keyboard, MotionEvent.ACTION_UP, x, y);
        layOut(keyboard, 600);
        touchAt(keyboard, MotionEvent.ACTION_DOWN, x, y);
        ime.onStartInputView(info, false);
        touchAt(keyboard, MotionEvent.ACTION_UP, x, y);
        touchAt(keyboard, MotionEvent.ACTION_DOWN, x, y);
        touchAt(keyboard, MotionEvent.ACTION_CANCEL, x, y);
        assertEquals("hg", editor.getText().toString());
    }

    @Test public void splitDragCanStartOnAnEdgeAndContinueOverKeys() {
        layOut(keyboard, 780);
        editor.setText("Ech bi z Soorsi");
        editor.setSelection(5);
        List<Integer> keys = recordKeys(ime.getCurrentInputConnection());
        float x = insideGap(letter("h"), -10), y = rowCentre(letter("h"));
        touchAt(keyboard, MotionEvent.ACTION_DOWN, x, y);
        touchAt(keyboard, MotionEvent.ACTION_MOVE, x + 43, y + 4);
        touchAt(keyboard, MotionEvent.ACTION_MOVE, x + 13, y);
        touchAt(keyboard, MotionEvent.ACTION_UP, x + 13, y);
        assertEquals(List.of(KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_LEFT), keys);
        assertFalse((boolean) ReflectionHelpers.getField(ime, "movingCursor"));
        assertEquals("Ech bi z Soorsi", editor.getText().toString());
        touchAt(keyboard, MotionEvent.ACTION_DOWN, x, y);
        touchAt(keyboard, MotionEvent.ACTION_MOVE, x - 8, y + 4);
        touchAt(keyboard, MotionEvent.ACTION_UP, x - 8, y + 4);
        assertEquals("Ech bgi z Soorsi", editor.getText().toString());
    }

    // Route the IME's arrows to the Android EditText just as a window would.
    private void deliverArrows() {
        ReflectionHelpers.setField(ime, "mStartedInputConnection",
                new InputConnectionWrapper(ime.getCurrentInputConnection(), false) {
                    @Override public boolean sendKeyEvent(KeyEvent event) {
                        return editor.dispatchKeyEvent(event);
                    }
                });
        editor.setLayoutParams(new ViewGroup.LayoutParams(400, ViewGroup.LayoutParams.WRAP_CONTENT));
        layOut(editor, 400);
    }

    @Test @Config(qualifiers="w780dp-h800dp-mdpi")
    public void splitHoldSelectsAndReversesWithoutLeavingShiftDown() throws Exception {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            activity.get().setContentView(keyboard);
            editor.setText("Ech bi z Soorsi");
            editor.setSelection(3);
            deliverArrows();
            holdFor(70);
            layOut(keyboard, 780);
            float x = 390, y = rowCentre(letter("g"));
            touchAt(keyboard, MotionEvent.ACTION_DOWN, x, y);
            holdFor(700);
            render(keyboard, 780, 0, "split-select");
            touchAt(keyboard, MotionEvent.ACTION_MOVE, x - 43, y);
            assertEquals(3, editor.getSelectionStart());
            assertEquals(0, editor.getSelectionEnd());
            touchAt(keyboard, MotionEvent.ACTION_UP, x - 28, y);
            assertEquals(3, editor.getSelectionStart());
            assertEquals(1, editor.getSelectionEnd());
            assertFalse((boolean) ReflectionHelpers.getField(ime, "movingCursor"));
            editor.setSelection(4);
            touchAt(keyboard, MotionEvent.ACTION_DOWN, x, y);
            touchAt(keyboard, MotionEvent.ACTION_UP, x + 28, y);
            assertEquals(6, editor.getSelectionStart());
            assertEquals(6, editor.getSelectionEnd());
            // In a narrow gap the faint keys make way for the selection icon. Holding
            // one of them types nothing on release.
            layOut(keyboard, 600);
            float edge = insideGap(letter("h"), -10);
            touchAt(keyboard, MotionEvent.ACTION_DOWN, edge, y);
            holdFor(700);
            render(keyboard, 600, 0, "split-tight-select");
            touchAt(keyboard, MotionEvent.ACTION_UP, edge, y);
            assertEquals("Ech bi z Soorsi", editor.getText().toString());
        }
    }

    private void twoThumbs(int action, float x0, float x1, float y) {
        thumbs(action, 1, y, new int[]{0, 1}, x0, x1);
    }

    private void thumbs(int action, int changed, float y, int[] pointers, float... x) {
        var ids = new MotionEvent.PointerProperties[x.length];
        var points = new MotionEvent.PointerCoords[x.length];
        for (int i = 0; i < x.length; i++) {
            ids[i] = new MotionEvent.PointerProperties();
            ids[i].id = pointers[i];
            points[i] = new MotionEvent.PointerCoords();
            points[i].x = x[i];
            points[i].y = y;
        }
        MotionEvent event = MotionEvent.obtain(10, 10, action | changed << MotionEvent.ACTION_POINTER_INDEX_SHIFT,
                x.length, ids, points, 0, 0, 1, 1, 0, 0, 0, 0);
        keyboard.dispatchTouchEvent(event);
        event.recycle();
    }

    @Test public void splitThumbsCanOverlapAcrossRealAndMirroredKeys() {
        layOut(keyboard, 780);
        View g = letter("g"), h = letter("h");
        float y = rowCentre(g);
        float copyG = insideGap(h, -20), copyH = insideGap(g, 20);
        float realG = insideGap(g, 0) - 20, realH = insideGap(h, -1) + 21;
        for (float[] pair : new float[][]{{realG, copyH}, {copyG, realH}, {copyH, copyG}}) {
            touchAt(keyboard, MotionEvent.ACTION_DOWN, pair[0], y);
            twoThumbs(MotionEvent.ACTION_POINTER_DOWN, pair[0], pair[1], y);
            twoThumbs(MotionEvent.ACTION_POINTER_UP, pair[0], pair[1], y);
            touchAt(keyboard, MotionEvent.ACTION_UP, pair[0], y);
        }
        assertEquals("ghghhg", editor.getText().toString());
    }

    @Test public void splitTrackpadOffersAccessibleMovementAndSelection() {
        layOut(keyboard, 780);
        View pad = find(keyboard, ime.getString(R.string.trackpad));
        assertTrue(pad.isFocusable());
        editor.setText("Lozärn");
        editor.setSelection(2);
        deliverArrows();
        assertTrue(pad.performAccessibilityAction(R.id.cursor_right, null));
        assertTrue(pad.performAccessibilityAction(R.id.select_right, null));
        assertEquals(3, editor.getSelectionStart());
        assertEquals(4, editor.getSelectionEnd());
        assertTrue(pad.performAccessibilityAction(R.id.select_left, null));
        assertTrue(pad.performAccessibilityAction(R.id.cursor_left, null));
        assertEquals(2, editor.getSelectionStart());
        assertEquals(2, editor.getSelectionEnd());
        layOut(keyboard, 599);
        assertEquals(View.GONE, pad.getVisibility());
    }

    @Test public void splitPadMovesByLineThenCharacterOnlyInMultilineText() throws Exception {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        ime.onStartInputView(info, false);
        editor.setInputType(info.inputType);
        editor.setText("Ech\nEch\nEch");
        editor.setSelection(5);
        deliverArrows();
        keyboard.suggest(new String[]{"Ech", "Ich", "I"});
        for (KeyTheme theme : KeyTheme.values()) {
            keyboard.applyTheme(theme);
            render(keyboard, 780, 0, "pad-" + theme.name());
        }
        float x = 390, y = rowCentre(letter("h"));
        touchAt(keyboard, MotionEvent.ACTION_DOWN, x, y);
        touchAt(keyboard, MotionEvent.ACTION_MOVE, x + 8, y - 33);
        assertEquals(1, editor.getSelectionEnd());
        touchAt(keyboard, MotionEvent.ACTION_MOVE, x + 23, y - 33);
        assertEquals(2, editor.getSelectionEnd());
        touchAt(keyboard, MotionEvent.ACTION_UP, x + 24, y + 32);
        assertEquals(10, editor.getSelectionEnd());
        View pad = find(keyboard, ime.getString(R.string.trackpad));
        assertTrue(pad.performAccessibilityAction(R.id.select_up, null));
        assertEquals(10, editor.getSelectionStart());
        assertEquals(6, editor.getSelectionEnd());
        assertTrue(pad.performAccessibilityAction(R.id.select_down, null));
        assertEquals(10, editor.getSelectionEnd());
        info.inputType = InputType.TYPE_CLASS_TEXT;
        ime.onStartInputView(info, false);
        layOut(keyboard, 780);
        assertFalse(pad.performAccessibilityAction(R.id.cursor_up, null));
        List<Integer> keys = recordKeys(ime.getCurrentInputConnection());
        float edge = insideGap(letter("h"), -12);
        touchAt(keyboard, MotionEvent.ACTION_DOWN, edge, y);
        touchAt(keyboard, MotionEvent.ACTION_UP, edge, y - 70);
        assertTrue(keys.isEmpty());
        assertEquals("Ech\nEch\nEch", editor.getText().toString());
    }

    @Test @Config(qualifiers="de-w600dp-h800dp-mdpi")
    public void splitHelpGerman() throws Exception { splitHelp(600, "de"); }

    @Test @Config(qualifiers="en-w780dp-h800dp-mdpi")
    public void splitHelpEnglish() throws Exception { splitHelp(780, "en"); }

    private void splitHelp(int width, String language) throws Exception {
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity app = activity.get();
            ViewGroup screen = app.findViewById(android.R.id.content);
            TextView hint = (TextView) find(screen, app.getString(R.string.split_hint));
            assertNotNull(hint);
            View scroll = screen.getChildAt(0);
            screen.measure(makeMeasureSpec(width, EXACTLY), makeMeasureSpec(480, EXACTLY));
            screen.layout(0, 0, width, 480);
            scroll.scrollTo(0, hint.getTop() - 240);
            render(screen, width, 480, "split-help-" + language);
            assertEquals(0, hint.getLayout().getEllipsisCount(hint.getLineCount() - 1));
        }
    }

    @Test public void splitGapIsNotAKeyNeighbour() {
        layOut(keyboard, 780);
        hit("w", .5f, .5f);
        hit("v", .88f, .06f);
        WordTaps taps = ReflectionHelpers.getField(ime, "taps");
        assertFalse(taps.alternatives("wv").containsKey("wh"));
        hit("a", .5f, .5f);
        hit("g", .5f, .05f);
        ime.type(" ");
        assertEquals("wvag ", editor.getText().toString());
    }

    @Test public void splitKeyboardUsesItsOwnNeighboursAndRespectsSpacing() throws Exception {
        Preferences prefs = new Preferences(ime);
        prefs.setSize(Size.LEFT, 28);
        prefs.setSize(Size.RIGHT, 10);
        prefs.setSize(Size.BOTTOM, 16);
        shadowOf(Looper.getMainLooper()).idle();
        render(keyboard, 712, 0, "split-spacing");
        assertSpacing(28, 10, 16);
        assertTrue(keyboard.nearbyLetters('5', List.of()).stream().noneMatch(n -> n.letter() == 'z'));
        typeKeys("h3llo ti.e ");
        assertEquals("hello time ", editor.getText().toString());
        keyboard.measure(makeMeasureSpec(720, AT_MOST), makeMeasureSpec(0, UNSPECIFIED));
        keyboard.layout(0, 0, keyboard.getMeasuredWidth(), keyboard.getMeasuredHeight());
        assertTrue(keyboard.split());
        assertEquals(720, keyboard.getWidth());
    }

    @Test public void numberPadSplitBottomRowKeepsDigitsAndControlsReachable() {
        info.inputType = InputType.TYPE_CLASS_NUMBER;
        ime.onStartInputView(info, false);
        layOut(keyboard, 780);
        assertTrue(keyboard.split());
        // NUMBER layer has 4 rows (indices 1-4); bottom row is index 4.
        ViewGroup bottom = (ViewGroup) keyboard.getChildAt(4);
        assertEquals(6, bottom.getChildCount());
        // cut=3: left half is [., 0, :], right half is [globe, erase, enter].
        View leftLast = bottom.getChildAt(2);   // ':'
        View rightFirst = bottom.getChildAt(3); // globe
        assertTrue("gap between number pad halves", rightFirst.getLeft() - leftLast.getRight() >= 48);
        // Both halves align with the digit rows above (cut=3 on 5-key rows).
        for (int i = 1; i <= 3; i++) {
            ViewGroup row = (ViewGroup) keyboard.getChildAt(i);
            assertEquals(leftLast.getRight(), row.getChildAt(2).getRight(), 2);
            assertEquals(rightFirst.getLeft(), row.getChildAt(3).getLeft(), 2);
        }
        // Tapping keys on both halves types the expected characters.
        tap("0"); tap(".");
        assertEquals("0.", editor.getText().toString());
        // The globe key is present on the right half.
        assertNotNull(find(bottom, ime.getString(R.string.choose)));
    }

    @Test public void foldUnfoldDuringHeldKeyStillTypesTheKey() {
        // Start unfolded (split), press a key, fold to narrow, release.
        layOut(keyboard, 800);
        assertTrue(keyboard.split());
        View key = letter("g");
        touchAt(key, MotionEvent.ACTION_DOWN, key.getWidth() / 2f, key.getHeight() / 2f);
        // Fold: re-layout at 500dp (below the 600dp threshold).
        layOut(keyboard, 500);
        assertFalse(keyboard.split());
        touchAt(key, MotionEvent.ACTION_UP, key.getWidth() / 2f, key.getHeight() / 2f);
        assertEquals("g", editor.getText().toString());

        // Reverse: start folded, press, unfold, release.
        editor.setText("");
        layOut(keyboard, 500);
        assertFalse(keyboard.split());
        View key2 = letter("h");
        touchAt(key2, MotionEvent.ACTION_DOWN, key2.getWidth() / 2f, key2.getHeight() / 2f);
        layOut(keyboard, 800);
        assertTrue(keyboard.split());
        touchAt(key2, MotionEvent.ACTION_UP, key2.getWidth() / 2f, key2.getHeight() / 2f);
        assertEquals("h", editor.getText().toString());
    }

    @Test public void addressFieldsSwapTheCommaWithTheirOwnSymbol() throws Exception {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
        ime.onStartInputView(info, false);
        render(keyboard,320,0,"email");
        render(keyboard,780,0,"email-wide");
        tap("a"); tap("@"); tap("b");
        assertNull(find(keyboard, ","));
        tap("?123");
        render(keyboard,320,0,"email-symbols");
        // The address key stays on the symbol page, with the comma on the row above it.
        assertNotNull(find(keyboard, "@"));
        assertNotNull(find(keyboard, ","));
        assertNull(find(keyboard, "_"));
        tap(","); tap("ABC");
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
        ime.onStartInputView(info, false);
        render(keyboard,320,0,"url");
        tap("/"); tap("?123"); tap(",");
        assertEquals("a@b,/,", editor.getText().toString());
        info.inputType = InputType.TYPE_CLASS_TEXT;
        ime.onStartInputView(info, false);
        tap(","); tap("?123"); tap("@"); tap("/");
        // A chat field keeps the comma and the at sign on the symbol page.
        assertNotNull(find(keyboard, ","));
        assertNotNull(find(keyboard, "@"));
    }

    @Test @Config(qualifiers="de-rCH-w360dp-h750dp-night-mdpi")
    public void darkPreview() throws Exception {
        keyboard.suggest(new String[]{"Ech","Guten","Hello"});
        render(keyboard,360,0,"dark");
        keyboard.applyTheme(KeyTheme.CLASSIC);
        render(keyboard,360,0,"classic-dark");
        KeyArt art = ReflectionHelpers.getField(keyboard, "art");
        assertEquals(KeyTheme.CLASSIC, art.theme);
        assertEquals(ime.getColor(R.color.bed), art.background);
        assertEquals(ime.getColor(R.color.ink), art.ink(KeyArt.Face.LETTER));
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            render(activity.get().findViewById(android.R.id.content),360,750,"de");
            render(activity.get().findViewById(android.R.id.content),320,1390,"learning-de");
        }
    }

    @Test public void importReviewSurvivesRecreationWithSelections() throws Exception {
        Uri uri = Uri.parse("content://test.provider/rotation.txt");
        String text = ("14.03.26, 17:15 - Alex: öppis Soorsisch\n"
                + "14.03.26, 17:23 - Other: privat\n").repeat(3);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            shadowOf(activity.getContentResolver()).registerInputStreamSupplier(uri,
                    () -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
            find(activity.findViewById(android.R.id.content), activity.getString(R.string.pick_chat)).performClick();
            activity.onActivityResult(ChatImport.PICK, Activity.RESULT_OK, new Intent().setData(uri));
            AlertDialog senders = afterRead(activity);
            senders.getListView().performItemClick(null, 0, 0);
            AlertDialog review = afterRead(activity);
            assertEquals(2, review.getListView().getCount());
            assertFalse(review.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
            // Keep only the first word checked, as a user mid-review would.
            review.getListView().performItemClick(null, 0, 0);
            ChatImport imports = ReflectionHelpers.getField(activity, "imports");
            ChatImport.Pending pending = imports.retain();
            assertNotNull(pending);
            assertEquals("Alex", pending.sender());
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
            // The recreated activity hands the snapshot to its own import flow.
            try (var recreated = Robolectric.buildActivity(MainActivity.class).setup()) {
                ChatImport fresh = ReflectionHelpers.getField(recreated.get(), "imports");
                fresh.restore(pending);
                AlertDialog restored = (AlertDialog) ShadowDialog.getLatestDialog();
                assertNotNull(restored);
                assertEquals(2, restored.getListView().getCount());
                assertTrue(restored.getListView().isItemChecked(0));
                assertFalse(restored.getListView().isItemChecked(1));
                assertTrue(restored.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
            }
        }
    }

    @Test public void importReReadsTheChosenFileWhenInterruptedMidRead() throws Exception {
        Uri uri = Uri.parse("content://test.provider/midread.txt");
        String text = ("14.03.26, 17:15 - Alex: öppis Soorsisch\n"
                + "14.03.26, 17:23 - Other: privat\n").repeat(3);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            shadowOf(activity.getContentResolver()).registerInputStreamSupplier(uri,
                    () -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
            find(activity.findViewById(android.R.id.content), activity.getString(R.string.pick_chat)).performClick();
            activity.onActivityResult(ChatImport.PICK, Activity.RESULT_OK, new Intent().setData(uri));
            ChatImport imports = ReflectionHelpers.getField(activity, "imports");
            ExecutorService worker = ReflectionHelpers.getField(imports, "worker");
            worker.submit(() -> {}).get(5, TimeUnit.SECONDS);
            // Rotation while the first read is in flight: the picked file stays pending.
            ChatImport.Pending pending = imports.retain();
            assertNotNull(pending);
            assertEquals(uri, pending.uri());
            assertNull(pending.sender());
            shadowOf(Looper.getMainLooper()).idle();
            try (var recreated = Robolectric.buildActivity(MainActivity.class).setup()) {
                ChatImport fresh = ReflectionHelpers.getField(recreated.get(), "imports");
                ExecutorService freshWorker = ReflectionHelpers.getField(fresh, "worker");
                fresh.restore(pending);
                freshWorker.submit(() -> {}).get(5, TimeUnit.SECONDS);
                shadowOf(Looper.getMainLooper()).idle();
                AlertDialog senders = (AlertDialog) ShadowDialog.getLatestDialog();
                assertNotNull(senders);
                assertEquals("Alex", senders.getListView().getItemAtPosition(0));
            }
        }
    }

    @Test public void failedReadIsReleasedInsteadOfRetriedAfterRotation() throws Exception {
        Uri uri = Uri.parse("content://test.provider/broken.txt");
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            // An unreadable provider fails the first read; nothing may stay pending.
            shadowOf(activity.getContentResolver()).registerInputStreamSupplier(uri, () -> null);
            find(activity.findViewById(android.R.id.content), activity.getString(R.string.pick_chat)).performClick();
            activity.onActivityResult(ChatImport.PICK, Activity.RESULT_OK, new Intent().setData(uri));
            ChatImport imports = ReflectionHelpers.getField(activity, "imports");
            ExecutorService worker = ReflectionHelpers.getField(imports, "worker");
            worker.submit(() -> {}).get(5, TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            assertNull(imports.retain());
        }
    }

    @Test public void openSenderPickerSurvivesRotation() throws Exception {
        Uri uri = Uri.parse("content://test.provider/picker.txt");
        String text = ("14.03.26, 17:15 - Alex: öppis Soorsisch\n"
                + "14.03.26, 17:23 - Other: privat\n").repeat(3);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            shadowOf(activity.getContentResolver()).registerInputStreamSupplier(uri,
                    () -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
            find(activity.findViewById(android.R.id.content), activity.getString(R.string.pick_chat)).performClick();
            activity.onActivityResult(ChatImport.PICK, Activity.RESULT_OK, new Intent().setData(uri));
            AlertDialog senders = afterRead(activity);
            assertEquals("Alex", senders.getListView().getItemAtPosition(0));
            ChatImport imports = ReflectionHelpers.getField(activity, "imports");
            ChatImport.Pending pending = imports.retain();
            assertNotNull(pending);
            assertEquals(uri, pending.uri());
            assertNull(pending.sender());
            assertNull(pending.words());
            try (var recreated = Robolectric.buildActivity(MainActivity.class).setup()) {
                ChatImport fresh = ReflectionHelpers.getField(recreated.get(), "imports");
                fresh.restore(pending);
                ExecutorService freshWorker = ReflectionHelpers.getField(fresh, "worker");
                freshWorker.submit(() -> {}).get(5, TimeUnit.SECONDS);
                shadowOf(Looper.getMainLooper()).idle();
                AlertDialog restored = (AlertDialog) ShadowDialog.getLatestDialog();
                assertNotNull(restored);
                assertEquals("Other", restored.getListView().getItemAtPosition(1));
            }
        }
    }

    private AlertDialog afterRead(MainActivity activity) throws Exception {
        ChatImport imports = ReflectionHelpers.getField(activity, "imports");
        ExecutorService worker = ReflectionHelpers.getField(imports, "worker");
        worker.submit(() -> {}).get(5, TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        return dialog;
    }

    @Test public void localChatImportAndRemoval() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            var prefs = new Preferences(activity);
            Uri uri = Uri.parse("content://test.provider/example.txt");
            String text = ("14.03.26, 17:15 - Alex: öppis Soorsisch\n"
                    + "14.03.26, 17:23 - Other: privat\n").repeat(3);
            shadowOf(activity.getContentResolver()).registerInputStreamSupplier(uri,
                    () -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
            View content = activity.findViewById(android.R.id.content);
            typeKeys("soorsikafi ".repeat(3));
            find(content, activity.getString(R.string.learning)).performClick();
            assertFalse(prefs.learning());
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
            render(content,320,1320,"manual-import");
            find(content, activity.getString(R.string.pick_chat)).performClick();
            Intent picker = shadowOf(activity).getNextStartedActivity();
            assertTrue(picker.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false));
            activity.onActivityResult(ChatImport.PICK, Activity.RESULT_OK, new Intent().setData(uri));
            AlertDialog senders = afterRead(activity);
            assertEquals("Alex", senders.getListView().getItemAtPosition(0));
            senders.getListView().performItemClick(null, 0, 0);
            var review = afterRead(activity);
            render(review.getWindow().getDecorView(), 320, 600, "review");
            assertEquals(2, review.getListView().getCount());
            assertFalse(review.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
            assertEquals("soorsisch   ·   3", review.getListView().getItemAtPosition(0));
            review.getListView().performItemClick(null, 0, 0);
            assertEquals(Map.of("soorsikafi", 3), prefs.learned());
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
            render(review.getWindow().getDecorView(), 320, 600, "checked");
            review.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertEquals(Map.of("soorsisch", 3, "soorsikafi", 3), prefs.learned());
            assertFalse(activity.getSharedPreferences("keyboard", 0).getAll().toString().contains("Alex"));
            find(content, activity.getString(R.string.review_saved, 2)).performClick();
            var manage = (AlertDialog) ShadowDialog.getLatestDialog();
            manage.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
            manage.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertEquals(2, prefs.learned().size());
            var confirm = (AlertDialog) ShadowDialog.getLatestDialog();
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(prefs.learned().isEmpty());
        }
    }

    @Test public void manualImportOffersWordsWithTypingLearningOff() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            var prefs = new Preferences(activity);
            Uri uri = Uri.parse("content://test.provider/learning-off.txt");
            String text = "14.03.26, 17:15 - Alex: soorsihafen\n".repeat(3);
            shadowOf(activity.getContentResolver()).registerInputStreamSupplier(uri,
                    () -> new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
            View content = activity.findViewById(android.R.id.content);
            find(content, activity.getString(R.string.learning)).performClick();
            assertFalse(prefs.learning());
            typeKeys("soorsiwiese ".repeat(3));
            assertTrue("typing must not learn while the switch is off", prefs.learned().isEmpty());
            activity.onActivityResult(ChatImport.PICK, Activity.RESULT_OK, new Intent().setData(uri));
            afterRead(activity).getListView().performItemClick(null, 0, 0);
            AlertDialog review = afterRead(activity);
            review.getListView().performItemClick(null, 0, 0);
            review.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertEquals(Map.of("soorsihafen", 3), prefs.learned());
            assertFalse("a manual import does not switch learning on", prefs.learning());
        }
        editor.setText("");
        ime.onStartInputView(info, true);
        typeKeys("soorsih");
        shadowOf(Looper.getMainLooper()).idle();
        tap("soorsihafen");
        assertEquals("soorsihafen ", editor.getText().toString());
        assertEquals(Map.of("soorsihafen", 3), new Preferences(ime).learned());
    }

    @Test public void learnsNewWordsAcrossFieldsAndSuggestsThemImmediately() {
        Preferences prefs = new Preferences(ime);
        typeKeys("Soorsilüt soorsilüt!");
        assertTrue(prefs.learned().isEmpty());
        assertFalse(ime.getSharedPreferences("keyboard", 0).getAll().toString().contains("soorsilüt"));
        ime.onFinishInputView(true);
        ime.onStartInputView(info, false);
        typeKeys("soorsilüt ");
        assertEquals(Map.of("soorsilüt", 3), prefs.learned());
        typeKeys("soorsil");
        shadowOf(Looper.getMainLooper()).idle();
        tap("soorsilüt");
        assertTrue(editor.getText().toString().endsWith("soorsilüt "));
        assertEquals(Map.of("soorsilüt", 3), new Preferences(ime).learned());
    }

    @Test public void rememberReadsFreshLearnedCountNotStaleSnapshot() throws Exception {
        Preferences prefs = new Preferences(ime);
        // Graduate a word through the normal flow.
        for (int i = 0; i < 3; i++) typeKeys("soorsilearn ");
        assertEquals(Map.of("soorsilearn", 3), prefs.learned());
        // Simulate the real-device condition where the preference listener has not
        // yet fired: the personal snapshot still shows the word as unknown.
        ReflectionHelpers.setField(ime, "personal", Vocabulary.EMPTY);
        ReflectionHelpers.setField(ime, "typedWord", "soorsilearn");
        // remember() must read fresh from prefs and increment the existing count.
        ReflectionHelpers.callInstanceMethod(ime, "remember");
        assertEquals(Map.of("soorsilearn", 4), prefs.learned());
        // A second call increments again, proving the fresh read is consistent.
        ReflectionHelpers.callInstanceMethod(ime, "remember");
        assertEquals(Map.of("soorsilearn", 5), prefs.learned());

        prefs.saveLearned(Map.of("soorsicap", 512));
        ReflectionHelpers.setField(ime, "typedWord", "soorsicap");
        ReflectionHelpers.callInstanceMethod(ime, "remember");
        assertEquals(Map.of("soorsicap", 512), prefs.learned());
    }

    // The snapshot behind canRemember() can miss a word that was just saved. The count still
    // reaches the limit and stops there.
    @Test public void learnedCountStopsAtTheLimitWithAStaleSnapshot() throws Exception {
        Preferences prefs = new Preferences(ime);
        prefs.saveLearned(Map.of("soorsicapped", 511));
        for (int i = 0; i < 2; i++) {
            ReflectionHelpers.setField(ime, "personal", Vocabulary.EMPTY);
            ReflectionHelpers.setField(ime, "typedWord", "soorsicapped");
            assertTrue(ReflectionHelpers.callInstanceMethod(ime, "canRemember",
                    ReflectionHelpers.ClassParameter.from(String.class, "soorsicapped")));
            ReflectionHelpers.callInstanceMethod(ime, "remember");
            assertEquals(Map.of("soorsicapped", 512), prefs.learned());
        }
    }

    private void renderSavedWords(AlertDialog dialog, int width, String name) throws IOException {
        View decor = dialog.getWindow().getDecorView();
        // Let the dialog lay out the button bar after its labels have changed.
        shadowOf(Looper.getMainLooper()).idle();
        render(decor, width, 600, name);
        for (int which : new int[]{AlertDialog.BUTTON_NEUTRAL, AlertDialog.BUTTON_NEGATIVE,
                AlertDialog.BUTTON_POSITIVE}) {
            View button = dialog.getButton(which);
            android.graphics.Rect visible = new android.graphics.Rect();
            assertTrue(name + " action " + which, button.isShown() && button.getGlobalVisibleRect(visible));
            assertEquals(name, button.getHeight(), visible.height());
        }
    }

    @Test @Config(qualifiers="en-rUS-w320dp-h650dp-mdpi")
    public void savedWordsPreviewEnglishNarrow() throws Exception { checkSavedWords(false, 320); }

    @Test @Config(qualifiers="en-rUS-w780dp-h650dp-mdpi")
    public void savedWordsPreviewEnglishUnfolded() throws Exception { checkSavedWords(false, 780); }

    @Test @Config(qualifiers="de-rCH-w320dp-h650dp-mdpi")
    public void savedWordsPreviewGermanNarrow() throws Exception { checkSavedWords(true, 320); }

    @Test @Config(qualifiers="de-rCH-w780dp-h650dp-mdpi")
    public void savedWordsPreviewGermanUnfolded() throws Exception { checkSavedWords(true, 780); }

    private void checkSavedWords(boolean german, int width) throws IOException {
        new Preferences(ime).saveLearned(Map.of("soorsiblick", 3, "soorsiland", 8,
                "schnööggezzöögli", 12, "ä", 1));
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            View content = activity.findViewById(android.R.id.content);
            find(content, activity.getString(R.string.review_saved, 4)).performClick();
            AlertDialog manage = (AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull(manage);
            View row = manage.getListView().getAdapter().getView(0, null, manage.getListView());
            String desc = row.getContentDescription().toString();
            assertTrue(desc, desc.contains(german ? "verwendet" : "used"));
            assertFalse(desc, desc.contains(german ? "Nachricht" : "message"));
            renderSavedWords(manage, width, (german ? "saved-words-de-" : "saved-words-") + width);
        }
    }

    @Test public void backspaceAfterSpaceDecrementsPendingLearnCount() {
        Preferences prefs = new Preferences(ime);
        // Type the word once, then exercise Space, Backspace, Space on the SAME
        // word. ime.backspace() runs the IME logic (unrecord); deliverBackspaceKey()
        // ensures the editor actually deletes the character in Robolectric.
        typeKeys("soorsiundo");
        for (int i = 0; i < 3; i++) {
            ime.type(" ");
            assertEquals("soorsiundo ", editor.getText().toString());
            ime.backspace();
            deliverBackspaceKey();
            assertEquals("soorsiundo", editor.getText().toString());
        }
        assertTrue("word rejected every time must not be learned", prefs.learned().isEmpty());
        // Now keep three completions on a fresh editor: the word should graduate.
        editor.setText("");
        editor.setSelection(0);
        for (int i = 0; i < 3; i++) {
            typeKeys("soorsiundo ");
        }
        assertEquals(Map.of("soorsiundo", 3), prefs.learned());
    }

    @Test public void backspaceOnUnrelatedOldSpaceDoesNotUnrecordOtherWords() {
        Preferences prefs = new Preferences(ime);
        // Type two different unknown words, each recorded once.
        typeKeys("zzalpha ");
        typeKeys("zzbeta ");
        assertEquals("zzalpha zzbeta ", editor.getText().toString());
        // Move cursor to just after "zzalpha " (index 8) and backspace deletes
        // that space. This unrecords "zzalpha" but must NOT affect "zzbeta".
        editor.setSelection(8);
        ime.backspace();
        deliverBackspaceKey();
        assertEquals("zzalphazzbeta ", editor.getText().toString());
        // "zzbeta" still has its original pending count. Two more completions graduate it.
        editor.setSelection(editor.getText().length());
        typeKeys("zzbeta ");
        typeKeys("zzbeta ");
        assertEquals(Map.of("zzbeta", 3), prefs.learned());
        // "zzalpha" was unrecorded and never re-typed, so it must not be learned.
        assertFalse(prefs.learned().containsKey("zzalpha"));
    }

    @Test public void backspaceWithSelectionDoesNotUnrecord() {
        Preferences prefs = new Preferences(ime);
        // Type a word and record it once.
        typeKeys("selectme ");
        assertEquals("selectme ", editor.getText().toString());
        // Select the entire word including the trailing space, then delete.
        editor.setSelection(0, 9);
        ime.backspace();
        deliverBackspaceKey();
        assertEquals("", editor.getText().toString());
        // The selection delete must NOT have unrecorded "selectme".
        // With the fix, the original record is intact: 2 more completions graduate it.
        typeKeys("selectme ");
        typeKeys("selectme ");
        assertEquals(Map.of("selectme", 3), prefs.learned());
    }

    @Test public void learnsRejectedCorrectionsOnlyWhenKept() {
        Preferences prefs = new Preferences(ime);
        for (int i = 0; i < 3; i++) typeKeys("vool ");
        assertEquals("cool cool cool ", editor.getText().toString());
        assertTrue(prefs.learned().isEmpty());
        for (int i = 0; i < 3; i++) {
            typeKeys("vool.");
            ime.backspace();
            ime.type(" ");
        }
        assertEquals(Map.of("vool", 3), prefs.learned());
        typeKeys("vool!");
        assertTrue(editor.getText().toString().endsWith("vool! "));
        prefs.saveLearned(Map.of());
        typeKeys("vool!");
        assertTrue(editor.getText().toString().endsWith("cool! "));
    }

    @Test public void onlyOwnCompleteWordsAreLearned() {
        Preferences prefs = new Preferences(ime);
        prefs.setCorrect(false);
        prefs.setAutoSpace(false);
        prefs.change("Soorsiluft", true);
        for (int i = 0; i < 3; i++) {
            ime.type("soorsileben"); // bulk insert
            ime.type(" ");
            editor.append("soorsisommer"); // external text
            ime.type(" ");
            typeKeys("ech esch ich the soorsiluft abc@soorsimail https://soorsilink #soorsitag test1soorsinum ");
            typeKeys("soorsi");
            ime.onStartInputView(info, true);
            typeKeys("garten ");
            typeKeys("soorsiwind! ");
        }
        assertEquals(Map.of("soorsiwind", 3), prefs.learned());
    }

    @Test public void enterAndEditsCountOnlyCompleteTypedWords() {
        Preferences prefs = new Preferences(ime);
        for (int i = 0; i < 3; i++) {
            editor.setText("");
            typeKeys("soorsihof");
            ime.enter();
            editor.setText("ende");
            editor.setSelection(0);
            typeKeys("soorsimitt ");
            editor.setText("");
            typeKeys("soorsizeile");
            editor.setSelection(4, 8);
            ime.type(" ");
        }
        assertEquals(Map.of("soorsihof", 3), prefs.learned());
    }

    @Test public void learningRespectsRestrictedFieldsAndSearches() {
        Preferences prefs = new Preferences(ime);
        for (int type : new int[]{InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_FILTER,
                InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE}) {
            info.inputType = type;
            ime.onStartInputView(info, true);
            typeKeys("soorsitest ".repeat(3));
        }
        info.inputType = InputType.TYPE_CLASS_TEXT;
        for (int option : new int[]{EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING, EditorInfo.IME_ACTION_SEARCH}) {
            info.imeOptions = option;
            ime.onStartInputView(info, true);
            typeKeys("soorsitest ".repeat(3));
        }
        info.imeOptions = EditorInfo.IME_ACTION_NONE;
        ime.onStartInputView(info, true);
        typeKeys("soorsitest ");
        assertTrue(prefs.learned().isEmpty());
    }

    @Test public void learningSwitchAndWordReview() throws Exception {
        Preferences prefs = new Preferences(ime);
        ime.getSharedPreferences("keyboard", 0).edit().putStringSet("imported", Set.of("soorsiland 8", "old invalid", "oops -3")).apply();
        ime.onStartInputView(info, true);
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            View content = activity.findViewById(android.R.id.content);
            View toggle = find(content, activity.getString(R.string.learning));
            typeKeys("soorsiblick soorsiblick ");
            toggle.performClick();
            assertFalse(prefs.learning());
            typeKeys("soorsiblick ".repeat(3));
            toggle.performClick();
            typeKeys("soorsiblick ");
            assertEquals(Map.of("soorsiland", 8), prefs.learned());
            typeKeys("soorsiblick soorsiblick ");
            assertEquals(Map.of("soorsiland", 8, "soorsiblick", 3), prefs.learned());
            assertFalse(ime.getSharedPreferences("keyboard", 0).contains("imported"));
            shadowOf(Looper.getMainLooper()).idle();
            render(content,320,990,"learning");
            find(content, activity.getString(R.string.review_saved, 2)).performClick();
            AlertDialog manage = (AlertDialog) ShadowDialog.getLatestDialog();
            var rows = manage.getListView();
            assertEquals("soorsiblick   ·   3", rows.getItemAtPosition(0));
            rows.performItemClick(null, 0, 0);
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
            render(manage.getWindow().getDecorView(),320,600,"learned-words");
            manage.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertEquals(Map.of("soorsiland", 8), prefs.learned());
            find(content, activity.getString(R.string.review_saved, 1)).performClick();
            manage = (AlertDialog) ShadowDialog.getLatestDialog();
            manage.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
            manage.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            assertEquals(1, prefs.learned().size());
            var confirm = (AlertDialog) ShadowDialog.getLatestDialog();
            confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(prefs.learned().isEmpty());
        }
    }

    @Test @Config(qualifiers="de-rCH-w320dp-h650dp-night-mdpi")
    public void preferAndForget() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            View content = activity.findViewById(android.R.id.content);
            find(content, activity.getString(R.string.prefer)).performClick();
            var dialog = (AlertDialog) ShadowDialog.getLatestDialog();
            View root = dialog.getWindow().getDecorView();
            ((EditText) root.findViewById(R.id.original)).setText("isch");
            ((EditText) root.findViewById(R.id.preferred)).setText("esch");
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
            render(root, 320, 650, "spelling");
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            Preferences prefs = new Preferences(activity);
            assertEquals(Map.of("isch", "esch"), prefs.preferred());
            ime.onStartInputView(info, true);
            ime.type("isch"); ime.type(" ");
            assertEquals("isch ", editor.getText().toString());
            ((com.google.android.material.chip.Chip) find(content, "isch → esch")).performCloseIconClick();
            assertTrue(prefs.preferred().isEmpty());
        }
    }

    @Test public void chooseThemeWhileKeyboardIsVisible() throws Exception {
        Preferences prefs = new Preferences(ime);
        assertEquals(KeyTheme.MEMPHIS, prefs.theme());
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            View content = activity.get().findViewById(android.R.id.content);
            render(content,320,720,"themes-setup");
            find(content, "Memphis").performClick();
            AlertDialog picker = (AlertDialog) ShadowDialog.getLatestDialog();
            shadowOf(Looper.getMainLooper()).idle();
            View panel = picker.getWindow().getDecorView();
            render(panel,320,650,"picker");
            tap(ime.getString(R.string.shift));
            find(panel,"Skull Club").performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertFalse(picker.isShowing());
            assertEquals(KeyTheme.SKULL, new Preferences(ime).theme());
            assertTrue(keyboard.uppercase());
            assertEquals(KeyTheme.SKULL, ((KeyArt) ReflectionHelpers.getField(keyboard, "art")).theme);
            render(content,360,800,"themes-selected");
            tap("Ä"); tap("1"); tap("2"); tap("3");
            assertEquals("Ä123", editor.getText().toString());
            keyboard.start(false, false, EditorInfo.IME_ACTION_SEND, false);
            render(keyboard,320,0,"skull-password");
            assertFalse(keyboard.wantsSuggestions());
        }
    }

    private static double relativeLuminance(int color) {
        double[] channels = new double[3];
        for (int i = 0; i < 3; i++) {
            double c = ((color >> (16 - i * 8)) & 0xff) / 255.0;
            channels[i] = c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
    }

    private static double contrastRatio(int a, int b) {
        double la = relativeLuminance(a), lb = relativeLuminance(b);
        double lighter = Math.max(la, lb), darker = Math.min(la, lb);
        return (lighter + 0.05) / (darker + 0.05);
    }

    // Renders the focusable current-theme swatch (not a dialog-hosted sample) at rest
    // and pressed via the standard View.draw() path. Border pixels must change when
    // pressed (the outline is drawn); center pixels must stay identical. A color-pair
    // check alone would pass even if the outline drawing code were deleted.
    private void assertSwatchOutlineDrawn() throws Exception {
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity main = activity.get();
            View content = main.findViewById(android.R.id.content);
            float density = main.getResources().getDisplayMetrics().density;
            int border = Math.round(8 * density); // outline: dp(2) inset + dp(2) stroke
            ThemePicker picker = ReflectionHelpers.getField(main, "themes");
            View current = ReflectionHelpers.getField(picker, "current");
            assertNotNull("current swatch", current);

            for (KeyTheme theme : KeyTheme.values()) {
                // Switch the current swatch to this theme via its package-private display().
                ReflectionHelpers.callInstanceMethod(current, "display",
                        ReflectionHelpers.ClassParameter.from(KeyTheme.class, theme));
                int width = Math.round(320 * density);
                current.measure(makeMeasureSpec(width, EXACTLY), makeMeasureSpec(0, UNSPECIFIED));
                current.layout(0, 0, width, current.getMeasuredHeight());
                int w = current.getWidth(), h = current.getHeight();
                assertTrue(theme.name() + " swatch has size", w > 0 && h > 0);

                Bitmap resting = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                current.draw(new Canvas(resting));
                boolean hasContent = false;
                for (int y = 0; y < h && !hasContent; y++)
                    for (int x = 0; x < w; x++)
                        if (resting.getPixel(x, y) != 0) { hasContent = true; break; }
                assertTrue(theme.name() + " resting render has content", hasContent);

                current.setPressed(true);
                assertTrue(theme.name() + " isPressed", current.isPressed());
                Bitmap pressed = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                current.draw(new Canvas(pressed));
                current.setPressed(false);

                int changedBorder = 0, changedCenter = 0;
                for (int y = 0; y < h; y++) {
                    for (int x = 0; x < w; x++) {
                        if (resting.getPixel(x, y) == pressed.getPixel(x, y)) continue;
                        boolean nearEdge = x < border || x >= w - border || y < border || y >= h - border;
                        if (nearEdge) changedBorder++; else changedCenter++;
                    }
                }
                assertTrue(theme.name() + " pressed must change border pixels (outline drawn), changed=" + changedBorder,
                        changedBorder > 0);
                assertEquals(theme.name() + " pressed must not change center pixels",
                        0, changedCenter);

                KeyArt art = new KeyArt(main, theme);
                double contrast = contrastRatio(art.background, art.ink(KeyArt.Face.WORD));
                assertTrue(theme.name() + " outline contrast " + contrast, contrast >= 3.0);
            }
        }
    }

    @Test public void swatchFocusOutlineVisibleDay() throws Exception {
        assertSwatchOutlineDrawn();
    }

    @Test @Config(qualifiers = "w360dp-h800dp-night-mdpi")
    public void swatchFocusOutlineVisibleNight() throws Exception {
        assertSwatchOutlineDrawn();
    }

    // Mate XT with a 2048 x 2232 display area at 80% keyboard height.
    @Test @Config(qualifiers="w712dp-h739dp-460dpi")
    public void changingEditorsKeepsTheUnfoldedKeyboardAtOneHeight() {
        keyboard.applyHeight(80);
        layOut(keyboard, 2048);
        int height = keyboard.getHeight();
        assertEquals(733, height);
        int address = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
        int comment = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        for (int type : new int[]{InputType.TYPE_CLASS_NUMBER, address, comment}) {
            info.inputType = type;
            ime.onStartInputView(info, false);
            layOut(keyboard, 2048);
            assertEquals(height, keyboard.getHeight());
            // Editing actions take the strip where there are no words to suggest.
            View cut = find(keyboard, ime.getString(R.string.cut));
            assertEquals(type == comment ? View.GONE : View.VISIBLE, cut.getVisibility());
            assertTrue(keyboard.getChildAt(0).getHeight() > 0);
            assertBottomRowFits();
        }
        ime.type("Yes");
        ime.onStartInputView(info, true);
        layOut(keyboard, 2048);
        assertEquals(height, keyboard.getHeight());
        assertEquals("Yes", editor.getText().toString());
        assertBottomRowFits();
    }

    @Test @Config(qualifiers="w712dp-h739dp-460dpi")
    public void shorterWindowKeepsSpaceAndEnterReachableAndRecovers() throws Exception {
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        info.imeOptions = EditorInfo.IME_ACTION_NONE;
        ime.onStartInputView(info, false);
        keyboard.applyHeight(80);
        keyboard.suggest(new String[]{"Yesterday", "Yes", "Yeshiva"});
        layOut(keyboard, 2048);
        int full = keyboard.getHeight();
        // During a switch the host can still be using the height without suggestions.
        int shortHeight = full - keyboard.getChildAt(0).getHeight();
        render(keyboard, 2048, shortHeight, "unfolded-short-window");
        assertBottomRowFits();
        keyboard.measure(makeMeasureSpec(2048, EXACTLY), makeMeasureSpec(shortHeight, AT_MOST));
        keyboard.layout(0, 0, 2048, keyboard.getMeasuredHeight());
        assertTrue(keyboard.getHeight() <= shortHeight);
        assertBottomRowFits();
        for (String label : new String[]{"Soorsi", ime.getString(R.string.enter)}) {
            View key = find(keyboard, label);
            float x = key.getLeft() + key.getWidth() / 2f;
            float y = ((View) key.getParent()).getTop() + key.getHeight() / 2f;
            touchAt(keyboard, MotionEvent.ACTION_DOWN, x, y);
            touchAt(keyboard, MotionEvent.ACTION_UP, x, y);
        }
        assertEquals(" \n", editor.getText().toString());
        render(keyboard, 2048, 0, "unfolded-restored");
        assertEquals(full, keyboard.getHeight());
        assertBottomRowFits();
    }

    private void assertBottomRowFits() {
        View bottom = keyboard.getChildAt(keyboard.rowCount() - 1);
        assertTrue(bottom.getHeight() > 0);
        assertEquals(keyboard.getHeight() - keyboard.getPaddingBottom(), bottom.getBottom());
    }

    private void assertSpacing(int left, int right, int bottom) {
        for (int i = 0; i < keyboard.rowCount(); ++i) {
            View row = keyboard.getChildAt(i);
            if (row.getVisibility() == View.GONE) continue;
            assertEquals(left, row.getLeft());
            assertEquals(right, keyboard.getWidth() - row.getRight());
        }
        assertEquals(bottom, keyboard.getPaddingBottom());
        assertBottomRowFits();
    }

    @Test public void spacingSlidersUpdateLiveAndResetIndependently() throws Exception {
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity main = activity.get();
            Slider left = main.findViewById(R.id.left_spacing_slider);
            Slider right = main.findViewById(R.id.right_spacing_slider);
            Slider bottom = main.findViewById(R.id.bottom_spacing_slider);
            layOut(keyboard, 360);
            assertSpacing(2, 2, 4);
            int keyHeight = keyboard.getChildAt(2).getHeight();
            tap(ime.getString(R.string.shift));
            shadowOf(Looper.getMainLooper()).idle();
            keyboard.suggest(new String[]{"Ech", "Soorsi", "Lozärn"});
            left.setValue(32);
            right.setValue(8);
            bottom.setValue(24);
            shadowOf(Looper.getMainLooper()).idle();
            render(keyboard, 360, 0, "spacing");
            render(main.findViewById(android.R.id.content), 360, 800, "spacing-settings");
            assertSpacing(32, 8, 24);
            assertEquals(keyHeight, keyboard.getChildAt(2).getHeight());
            assertTrue(keyboard.uppercase());
            assertNotNull(find(keyboard, "Lozärn"));
            // Dispatch through the keyboard, including the new offset of the row.
            for (String name : new String[]{"Q", "ü", ime.getString(R.string.space)}) {
                View key = find(keyboard, name);
                fingers(MotionEvent.ACTION_DOWN, key);
                fingers(MotionEvent.ACTION_UP, key);
            }
            assertEquals("Qü ", editor.getText().toString());

            tap("?123");
            main.findViewById(R.id.reset_right_spacing).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            layOut(keyboard, 360);
            assertSpacing(32, 2, 24);
            assertNotNull(find(keyboard, "ABC"));
            assertFalse(main.findViewById(R.id.reset_right_spacing).isEnabled());
            assertTrue(main.findViewById(R.id.reset_left_spacing).isEnabled());

            keyboard = (Keyboard) ime.onCreateInputView();
            info.inputType = InputType.TYPE_CLASS_NUMBER;
            ime.onStartInputView(info, false);
            layOut(keyboard, 360);
            assertSpacing(32, 2, 24);
            main.findViewById(R.id.reset_bottom_spacing).performClick();
            main.findViewById(R.id.reset_left_spacing).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            layOut(keyboard, 360);
            assertSpacing(2, 2, 4);
        }
    }

    @Test public void limitedWindowsReduceSpacingOnlyUntilThereIsRoomAgain() throws Exception {
        Preferences prefs = new Preferences(ime);
        prefs.setSize(Size.LEFT, 48);
        prefs.setSize(Size.RIGHT, 16);
        prefs.setSize(Size.BOTTOM, 64);
        shadowOf(Looper.getMainLooper()).idle();
        keyboard.applyTheme(KeyTheme.SKULL);
        keyboard.suggest(new String[]{"Ech", "Soorsi", "Lozärn"});
        render(keyboard, 320, 190, "spacing-limited");
        assertSpacing(42, 14, 16);
        assertTrue(find(keyboard, "q").getWidth() >= 24);
        assertTrue(find(keyboard, ime.getString(R.string.space)).getHeight() >= 28);
        layOut(keyboard, 712);
        assertSpacing(48, 16, 64);
        assertEquals(314 + 64, keyboard.getHeight());
    }

    @Test @Config(qualifiers="w712dp-h739dp-460dpi")
    public void webFieldWithSpacingKeepsBottomKeysReachableInShortWindow() throws Exception {
        Preferences prefs = new Preferences(ime);
        prefs.setSize(Size.HEIGHT, 80);
        prefs.setSize(Size.LEFT, 32);
        prefs.setSize(Size.RIGHT, 8);
        prefs.setSize(Size.BOTTOM, 64);
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE;
        info.imeOptions = EditorInfo.IME_ACTION_NONE;
        ime.onStartInputView(info, false);
        shadowOf(Looper.getMainLooper()).idle();
        render(keyboard, 2048, 618, "spacing-short-window");
        assertBottomRowFits();
        assertTrue(keyboard.getPaddingBottom() < 184);
        TextView g = (TextView) letter("g");
        float compactTextSize = g.getTextSize();
        for (String label : new String[]{"Soorsi", ime.getString(R.string.enter)}) {
            View key = find(keyboard, label);
            fingers(MotionEvent.ACTION_DOWN, key);
            fingers(MotionEvent.ACTION_UP, key);
        }
        assertEquals(" \n", editor.getText().toString());
        layOut(keyboard, 2048);
        assertSpacing(92, 23, 184);
        assertEquals(721 + 184, keyboard.getHeight());
        assertTrue(g.getTextSize() > compactTextSize);
    }

    @Test @Config(qualifiers="w720dp-h360dp-land-xhdpi")
    public void spacingScalesWithDensityAndLeavesRoomForTheEditor() throws Exception {
        Preferences prefs = new Preferences(ime);
        prefs.setSize(Size.LEFT, 0);
        prefs.setSize(Size.RIGHT, 32);
        prefs.setSize(Size.BOTTOM, 64);
        prefs.setSize(Size.HEIGHT, 130);
        shadowOf(Looper.getMainLooper()).idle();
        render(keyboard, 1440, 0, "spacing-land");
        assertSpacing(0, 64, 128);
        assertEquals(504, keyboard.getHeight());
        prefs.setSize(Size.BOTTOM, 0);
        shadowOf(Looper.getMainLooper()).idle();
        layOut(keyboard, 1440);
        assertSpacing(0, 64, 0);
    }

    @Test @Config(qualifiers="w720dp-h360dp-land-xhdpi")
    public void compactHeightAndSkullScale() throws Exception {
        keyboard.applyTheme(KeyTheme.SKULL);
        keyboard.suggest(new String[]{"Eifach","schriibe","Soorsi"});
        render(keyboard,1440,0,"land");
        assertTrue(keyboard.getHeight() <= 440);
        keyboard.applyHeight(130);
        render(keyboard,1440,0,"land-tall");
        assertTrue(keyboard.getHeight() <= 504);
        tap("9"); tap("a");
        assertEquals("9a",editor.getText().toString());
    }

    @Test public void heightSliderUpdatesLivePersistsAndResets() throws Exception {
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity main = activity.get();
            Slider slider = main.findViewById(R.id.height_slider);
            View reset = main.findViewById(R.id.reset_height);
            assertEquals(100, slider.getValue(), 0);
            assertEquals(main.getColor(R.color.lake), slider.getTrackActiveTintList().getDefaultColor());
            assertEquals(main.getColor(R.color.slider_track), slider.getTrackInactiveTintList().getDefaultColor());
            assertFalse(reset.isEnabled());
            keyboard.suggest(new String[]{"Ech", "Soorsi", "Lozärn"});
            slider.setValue(80);
            shadowOf(Looper.getMainLooper()).idle();
            render(keyboard,320,0,"height-small");
            assertEquals(254, keyboard.getHeight());
            tap("a"); tap("2");
            slider.setValue(130);
            shadowOf(Looper.getMainLooper()).idle();
            assertTrue(reset.isEnabled());
            render(main.findViewById(android.R.id.content),320,740,"height-settings");
            render(keyboard,360,0,"height-tall");
            assertEquals(411, keyboard.getHeight());
            assertEquals(130, new Preferences(ime).heightPercent());
            Keyboard fresh = (Keyboard) ime.onCreateInputView();
            ime.onStartInputView(info, true);
            render(fresh,780,0,"height-unfolded");
            assertEquals(411, fresh.getHeight());
            reset.performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(100, slider.getValue(), 0);
            assertEquals(100, new Preferences(ime).heightPercent());
            render(fresh,360,0,"height-reset");
            assertEquals(318, fresh.getHeight());
            assertEquals("a2",editor.getText().toString());
        }
    }
}
