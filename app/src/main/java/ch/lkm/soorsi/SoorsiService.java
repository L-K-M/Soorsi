package ch.lkm.soorsi;

import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.Toast;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ch.lkm.soorsi.Preferences.Size;

public final class SoorsiService extends InputMethodService implements Keyboard.Listener {
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refresh;
    private Keyboard board;
    private Prediction model;
    private Preferences prefs;
    private final WordLearner learner = new WordLearner();
    private final WordTaps taps = new WordTaps();
    private String typedWord = "";
    private boolean learningAllowed;
    private final SharedPreferences.OnSharedPreferenceChangeListener preferencesChanged = (data, key) -> {
        if (board == null) return;
        if (Preferences.LEARNING.equals(key)) {
            typedWord = "";
            learner.clear();
        }
        if (Preferences.LEARNED.equals(key) || "words".equals(key) || "preferred".equals(key)) {
            if (Preferences.LEARNED.equals(key) && data.getStringSet(key, java.util.Collections.emptySet()).isEmpty()) learner.clear();
            reloadVocabulary();
        }
        if ("theme".equals(key)) board.applyTheme(prefs.theme());
        if (Size.HEIGHT.key.equals(key)) board.applyHeight(prefs.heightPercent());
        if (Size.LEFT.key.equals(key) || Size.RIGHT.key.equals(key) || Size.BOTTOM.key.equals(key)) {
            board.applySpacing(prefs);
        }
        if ("haptic".equals(key)) board.setHapticEnabled(prefs.haptic());
    };
    private Vocabulary personal = Vocabulary.EMPTY;
    private boolean active, predict, multiLine, movingCursor;
    private int action, capsMode;
    private String offeredFor, restoredText;
    // Text before the cursor right after a space tap changed it; used to verify
    // that a double-tap's second tap still refers to the same insertion.
    private String spaceContext;
    private AutoSpace automaticSpace;
    private Undo undo;
    private Field field;
    private InputConnection fieldConnection;
    // Compared by value, because Android hands over a new EditorInfo each time.
    private record Field(int type, int options, int id, String name, String app, String hint) {
        static Field of(EditorInfo info) {
            return new Field(info.inputType, info.imeOptions, info.fieldId, info.fieldName, info.packageName,
                    info.hintText == null ? null : info.hintText.toString());
        }
    }
    private record Undo(String before, String inserted, String original, boolean typed) {}

    private void reloadVocabulary() {
        if (!active || !predict) return;
        personal = prefs.vocabulary();
        requestPredictions();
    }

    @Override public void onCreate() {
        super.onCreate();
        prefs = new Preferences(this);
        prefs.listen(preferencesChanged);
        AssetManager assets = getAssets();
        loader.execute(() -> {
            try {
                Prediction data = new Prediction(assets.open("words.bin"), assets.open("german.txt"),
                        assets.open("english.txt"), assets.open("soorsi.txt"));
                main.post(() -> {
                    model = data;
                    requestPredictions();
                });
            } catch (IOException ignored) {
                // Standard keys still work if an asset can't be opened.
            }
        });
    }

    @Override public View onCreateInputView() {
        board = new Keyboard(this, this);
        return board;
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    static boolean predictionsAllowed(EditorInfo info) {
        int type = info.inputType;
        if ((type & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT ||
                (type & InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0 ||
                (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0) return false;
        return switch (type & InputType.TYPE_MASK_VARIATION) {
            case InputType.TYPE_TEXT_VARIATION_NORMAL, InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE,
                    InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE, InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT,
                    InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT, InputType.TYPE_TEXT_VARIATION_FILTER -> true;
            default -> false;
        };
    }

    private static String addressKey(EditorInfo info) {
        if ((info.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return ",";
        return switch (info.inputType & InputType.TYPE_MASK_VARIATION) {
            case InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> "@";
            case InputType.TYPE_TEXT_VARIATION_URI -> "/";
            default -> ",";
        };
    }

    // Name and address fields ask for capitals even though they get no predictions.
    static boolean capsAllowed(EditorInfo info) {
        if ((info.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false;
        return switch (info.inputType & InputType.TYPE_MASK_VARIATION) {
            case InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                    InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_URI,
                    InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                    InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> false;
            default -> true;
        };
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (board == null) return;
        Field next = Field.of(info);
        // Apps restart input while you type, e.g. after adding a mention. Keep the symbols, Caps Lock and undo.
        InputConnection ic = getCurrentInputConnection();
        // Anonymous web inputs can report identical EditorInfo for two different fields.
        boolean same = restarting && active && board.started() && next.equals(field)
                && info.fieldId > 0 && ic != null && ic == fieldConnection
                && (info.inputType & InputType.TYPE_MASK_VARIATION) != InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT;
        spaceContext = null;
        movingCursor = false;
        fieldConnection = ic;
        field = next;
        active = true;
        typedWord = "";
        taps.clear();
        // Text left composing by another keyboard would be replaced by our first commitText.
        if (ic != null) ic.finishComposingText();
        if (!same) {
            undo = null;
            restoredText = null;
            automaticSpace = null;
        }
        offeredFor = null;
        int type = info.inputType & InputType.TYPE_MASK_CLASS;
        boolean numbers = type == InputType.TYPE_CLASS_NUMBER || type == InputType.TYPE_CLASS_PHONE
                || type == InputType.TYPE_CLASS_DATETIME;
        predict = predictionsAllowed(info);
        personal = predict ? prefs.vocabulary() : Vocabulary.EMPTY;
        capsMode = capsAllowed(info) ? info.inputType & (InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_CAP_WORDS) : 0;
        action = (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
                ? EditorInfo.IME_ACTION_NONE : info.actionLabel != null ? info.actionId : info.imeOptions & EditorInfo.IME_MASK_ACTION;
        learningAllowed = predict && (info.inputType & InputType.TYPE_MASK_VARIATION) != InputType.TYPE_TEXT_VARIATION_FILTER
                && (info.imeOptions & EditorInfo.IME_MASK_ACTION) != EditorInfo.IME_ACTION_SEARCH;
        multiLine = type == InputType.TYPE_CLASS_TEXT && (info.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        if (same) board.autoShift(shouldCapitalize());
        else board.start(numbers, predict, action, shouldCapitalize(), addressKey(info));
        requestPredictions();
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        reset();
        super.onFinishInputView(finishingInput);
    }

    @Override public void onFinishInput() {
        reset();
        super.onFinishInput();
    }

    private void reset() {
        active = false;
        field = null;
        movingCursor = false;
        fieldConnection = null;
        learningAllowed = false;
        typedWord = "";
        taps.clear();
        undo = null;
        restoredText = null;
        automaticSpace = null;
        spaceContext = null;
        offeredFor = null;
        personal = Vocabulary.EMPTY;
        main.removeCallbacks(refresh);
        if (board != null) board.clearSuggestions();
    }

    @Override public void onDestroy() {
        reset();
        learner.clear();
        prefs.stopListening(preferencesChanged);
        loader.shutdownNow();
        super.onDestroy();
    }

    @Override public void onUpdateSelection(int oldStart, int oldEnd, int start, int end, int from, int to) {
        super.onUpdateSelection(oldStart, oldEnd, start, end, from, to);
        if (movingCursor && start == end) return;
        if (active && capsMode != 0) board.followCursor(shouldCapitalize());
        if (active && start != end) {
            typedWord = "";
            taps.clear();
            undo = null;
            restoredText = null;
            automaticSpace = null;
            spaceContext = null;
            offeredFor = null;
            board.clearSuggestions();
            main.removeCallbacks(refresh);
        } else requestPredictions();
    }

    private boolean shouldCapitalize() {
        InputConnection ic = getCurrentInputConnection();
        return capsMode != 0 && ic != null && ic.getCursorCapsMode(capsMode) != 0;
    }

    @Override public void requestPredictions() {
        main.removeCallbacks(refresh);
        if (active && board.wantsSuggestions() && model != null) main.post(refresh);
    }

    private static final int CONTEXT = 96;

    private static String tail(String text) {
        int start = Math.max(0, text.length() - CONTEXT);
        // Keep the window within CONTEXT UTF-16 units: a surrogate pair split at
        // the window start is dropped entirely, so tail() never returns more units
        // than before() reads and both context paths agree on the same text.
        if (start > 0 && start < text.length() && Character.isLowSurrogate(text.charAt(start))) {
            start++;
        }
        return text.substring(start);
    }

    private static String before(InputConnection ic) {
        CharSequence text = ic.getTextBeforeCursor(CONTEXT, 0);
        if (text == null) return null;
        String s = text.toString();
        if (s.length() > CONTEXT) {
            // Some editors back off to avoid splitting a pair and return an extra
            // unit; retake the canonical window.
            s = s.substring(s.length() - CONTEXT);
        }
        if (!s.isEmpty() && Character.isLowSurrogate(s.charAt(0))) {
            // The window starts mid-pair; drop the orphaned low surrogate so this
            // matches tail()'s normalization of the same underlying text.
            s = s.substring(1);
        }
        return s;
    }

    private void refresh() {
        if (!active || !board.wantsSuggestions()) return;
        InputConnection ic = getCurrentInputConnection();
        suggest(ic == null ? null : before(ic), false);
    }

    private void suggest(String text, boolean checkedBoundary) {
        InputConnection ic = getCurrentInputConnection();
        CharSequence next = checkedBoundary ? "" : ic == null ? null : following(ic);
        if (text == null || next == null || continuesWord(next)) {
            offeredFor = null;
            taps.clear();
            board.clearSuggestions();
        } else {
            Prediction.Context context = Prediction.Context.parse(text);
            var alternatives = tapAlternatives(text, context);
            offeredFor = text;
            board.suggest(model.suggest(context, board.uppercase(), personal, alternatives));
        }
    }

    private NavigableMap<String, Integer> tapAlternatives(String text, Prediction.Context context) {
        // The cursor can move to another copy of the word before the next refresh.
        if (offeredFor != null && !offeredFor.equals(text)) taps.clear();
        return taps.alternatives(context.prefix());
    }

    // null means a selection or an editor that can't supply context.
    private static CharSequence following(InputConnection ic) {
        CharSequence selection = ic.getSelectedText(0);
        if (selection != null && selection.length() != 0) return null;
        return ic.getTextAfterCursor(1, 0);
    }

    private static boolean continuesWord(CharSequence next) {
        if (next.length() == 0) return false;
        char c = next.charAt(0);
        return Character.isLetterOrDigit(c) || c == '\'' || c == '’';
    }

    // Also null when the next character isn't whitespace.
    private static CharSequence safeFollowing(InputConnection ic) {
        CharSequence next = following(ic);
        return next != null && (next.length() == 0 || Character.isWhitespace(next.charAt(0))) ? next : null;
    }

    private boolean replace(InputConnection ic, String expected, String original, String replacement) {
        return replaceAtBoundary(ic, expected, original, replacement, false) != null;
    }

    // Guard both ends and use the same cursor check to avoid adding a space before existing whitespace.
    private String replaceAtBoundary(InputConnection ic, String expected, String original,
                                     String replacement, boolean addSpace) {
        CharSequence next = safeFollowing(ic);
        if (next == null) return null;
        if (addSpace && next.length() == 0) replacement += " ";
        return swap(ic, expected, original, replacement) ? replacement : null;
    }

    private static boolean swap(InputConnection ic, String expected, String original, String replacement) {
        if (!expected.endsWith(original) || !expected.equals(before(ic))) return false;
        ic.beginBatchEdit();
        try {
            if (!original.isEmpty() && !ic.deleteSurroundingText(original.length(), 0)) return false;
            if (ic.commitText(replacement, 1)) return true;
            if (!original.isEmpty()) ic.commitText(original, 1);
            return false;
        } finally {
            ic.endBatchEdit();
        }
    }

    private void changed(boolean checkCaps) { changed(checkCaps, null, false); }

    // A boundary edit at a verified cursor leaves the text to its right unchanged.
    // Reuse the result for display only. A later replacement still verifies both ends.
    private void changed(boolean checkCaps, String after, boolean checkedBoundary) {
        offeredFor = null;
        if (checkCaps) board.autoShift(shouldCapitalize());
        main.removeCallbacks(refresh);
        if (!active || !board.wantsSuggestions() || model == null) return;
        if (after == null) main.post(refresh);
        else suggest(after, checkedBoundary);
    }

    private boolean followSpace(InputConnection ic, AutoSpace pending, String text) {
        if (!pending.fresh()) {
            if (text.equals("@")) return joinEmail(ic, pending);
            if (!pending.domain() || !(text.equals(" ") || text.equals("/") || text.equals("?"))) return false;
            return joinDomain(ic, pending, text);
        }
        String expected = pending.before();
        if (text.equals(" ")) return safeFollowing(ic) != null && expected.equals(before(ic));
        if (text.length() != 1) return false;
        boolean number = pending.joinsNumber(text);
        if (!number && !AutoSpace.punctuation(text) && !")]}»”\"".contains(text)) return false;
        String joined = replaceAtBoundary(ic, expected, " ", text, !number && prefs.autoSpace());
        if (joined == null) return false;
        if (joined.endsWith(" ")) {
            automaticSpace = new AutoSpace(tail(expected.substring(0, expected.length() - 1) + joined));
        }
        return true;
    }

    // While automatic spaces are still being tracked, an at sign is strong evidence that the
    // dotted fragments typed since the last real boundary are the local part of an email address.
    private boolean joinEmail(InputConnection ic, AutoSpace pending) {
        String expected = tail(pending.before() + pending.suffix());
        String original = pending.local();
        if (original == null || !original.contains(". ") || !expected.endsWith(original)) return false;
        // Only join automatic gaps. An explicit tap on Space clears the pending candidate.
        String inserted = original.replace(". ", ".") + "@";
        if (!replace(ic, expected, original, inserted)) return false;
        String after = tail(expected.substring(0, expected.length() - original.length()) + inserted);
        undo = new Undo(after, inserted, original, false);
        return true;
    }

    private boolean joinDomain(InputConnection ic, AutoSpace pending, String text) {
        String expected = tail(pending.before() + pending.suffix());
        String original = " " + pending.suffix();
        String inserted = Prediction.lower(pending.suffix()) + text;
        if (!replace(ic, expected, original, inserted)) return false;
        String after = tail(expected.substring(0, expected.length() - original.length()) + inserted);
        if (!text.isEmpty()) undo = new Undo(after, inserted, original, false);
        return true;
    }

    private boolean learning() {
        return learningAllowed && prefs.learning();
    }

    // Editor context can verify a word, but only Soorsi key taps supply its letters.
    private boolean canRemember(String current) {
        if (!learning() || model == null || !WordLearner.eligible(typedWord)
                || current == null || !current.endsWith(typedWord)) return false;
        int start = current.length() - typedWord.length();
        if (start > 0 && !Character.isWhitespace(current.charAt(start - 1))) return false;
        String key = Prediction.lower(typedWord);
        if (model.knows(key)) return false;
        Integer count = personal.learned().get(key);
        return count == null ? !personal.protectedSpelling(key) : count < 512;
    }

    private void remember() {
        String key = Prediction.lower(typedWord);
        boolean learned = personal.learned().containsKey(key);
        if (!learned && !learner.record(typedWord)) return;
        Map<String, Integer> saved = prefs.learned();
        saved.merge(key, learned ? 1 : WordLearner.USES, Integer::sum);
        prefs.saveLearned(saved);
    }

    private boolean finishWord(InputConnection ic, String text, boolean mark, AutoSpace pending, String current) {
        boolean correct = model != null && prefs.correct();
        boolean space = mark && prefs.autoSpace();
        if (!correct && !space && typedWord.isEmpty()) return false;
        if (current == null || current.isEmpty()) return false;
        Prediction.Context context = correct ? Prediction.Context.parse(current) : null;
        String token = context == null ? "" : context.prefix();
        int start = current.length() - token.length();
        String fix = context != null && !current.equals(restoredText)
                && (start == 0 || Character.isWhitespace(current.charAt(start - 1)))
                ? model.correction(context, personal, tapAlternatives(current, context)) : null;
        boolean prose = !mark || AutoSpace.shouldAdd(current, text);
        space = space && prose;
        if (fix != null) {
            String inserted = replaceAtBoundary(ic, current, token, fix + text, space);
            if (inserted == null) return false;
            String after = tail(current.substring(0, start) + inserted);
            undo = new Undo(after, inserted, token, token.equals(typedWord));
            if (mark && inserted.endsWith(" ")) automaticSpace = new AutoSpace(after);
            return true;
        }
        boolean learn = prose && canRemember(current);
        if (!space && !learn) return false;
        CharSequence next = safeFollowing(ic);
        if (next == null) return false;
        space = space && next.length() == 0;
        String boundary = space ? text + " " : text;
        if (!ic.commitText(boundary, 1)) return false;
        if (space) {
            String after = tail(current + boundary);
            automaticSpace = text.equals(".") ? AutoSpace.afterDot(after, current, pending) : new AutoSpace(after);
        }
        if (learn) remember();
        return true;
    }

    @Override public void type(String text) {
        type(text, Collections.emptyList());
    }

    @Override public void type(String text, List<SwissKeys.Neighbour> nearby) {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null) return;
        boolean space = text.equals(" ");
        undo = null;
        AutoSpace pending = automaticSpace;
        automaticSpace = null;
        boolean mark = AutoSpace.punctuation(text);
        boolean handled = pending != null && followSpace(ic, pending, text);
        String prior = null;
        if (!handled && predict && (space || mark)) {
            prior = before(ic);
            handled = finishWord(ic, text, mark, pending, prior);
        }
        restoredText = null;
        boolean committed = !handled && ic.commitText(text, 1);
        if (predict && committed) taps.append(text, nearby);
        else taps.clear();
        if (committed && pending != null) automaticSpace = pending.extend(text);
        if (committed && learning() && text.length() == 1 && Character.isLetter(text.charAt(0))
                && typedWord.length() < WordLearner.MAX_LENGTH) {
            typedWord += text;
        } else typedWord = "";
        String after = null;
        if (handled && undo != null) after = undo.before();
        else if (handled && automaticSpace != null) after = automaticSpace.before();
        else if (prior != null && (committed || handled)) after = tail(prior + text);
        // A swallowed space after punctuation never arms the double-tap shortcut.
        spaceContext = space && predict && after != null && after.endsWith(" ") ? after : null;
        changed(space || mark || (automaticSpace != null && automaticSpace.fresh())
                || (capsMode & InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0, after, handled);
    }

    // A held suggestion adds the word to My words; tap still completes it.
    @Override public void saveWord(String word) {
        InputConnection ic = getCurrentInputConnection();
        if (!active || !predict || !board.wantsSuggestions() || word.isEmpty() || ic == null
                || offeredFor == null || !offeredFor.equals(before(ic))) return;
        prefs.change(word, true);
        Toast.makeText(this, getString(R.string.remember, word), Toast.LENGTH_SHORT).show();
    }

    @Override public void choose(String word) {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null || !board.wantsSuggestions() || offeredFor == null || word.isEmpty()) return;
        undo = null;
        restoredText = null;
        typedWord = "";
        taps.clear();
        spaceContext = null;
        Prediction.Context context = Prediction.Context.parse(offeredFor);
        String original = offeredFor;
        CharSequence next = following(ic);
        // A line break still gets a space, so that you can carry on with that line.
        boolean space = next != null && (next.length() == 0 || next.charAt(0) == '\n');
        String inserted = space ? word + " " : word;
        if (next != null && !continuesWord(next) && swap(ic, original, context.prefix(), inserted)) {
            String after = original.substring(0, original.length() - context.prefix().length()) + inserted;
            automaticSpace = space ? new AutoSpace(tail(after)) : null;
            changed(true, tail(after), true);
        } else requestPredictions();
    }

    @Override public void backspace() {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null) return;
        Undo last = undo;
        undo = null;
        AutoSpace pending = automaticSpace;
        boolean partialDomain = pending != null && !pending.fresh()
                && tail(pending.before() + pending.suffix()).equals(before(ic));
        boolean restored = last != null ? replace(ic, last.before, last.inserted, last.original)
                : automaticSpace != null && automaticSpace.fresh() && replace(ic, automaticSpace.before(), " ", "");
        // The next space or mark must let the user keep the spelling they just restored.
        restoredText = restored && last != null ? before(ic) : null;
        if (restored) taps.clear();
        else taps.backspace();
        if (restored) typedWord = last != null && last.typed && learning() ? last.original : "";
        else if (!typedWord.isEmpty()) typedWord = typedWord.substring(0, typedWord.length() - 1);
        automaticSpace = null;
        spaceContext = null;
        if (!restored) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
            if (partialDomain) automaticSpace = pending.shortened();
        }
        changed(true);
    }

    private static boolean blank(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    // One step for TalkBack and Switch Access users, who cannot hold Backspace.
    // Removes the whitespace before the cursor together with the chunk of text before it.
    // Restricted fields keep the ordinary Backspace: they never hand out text context.
    @Override public void deleteWord() {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null) return;
        if (!predict) {
            backspace();
            return;
        }
        undo = null;
        restoredText = null;
        automaticSpace = null;
        typedWord = "";
        taps.clear();
        spaceContext = null;
        CharSequence selection = ic.getSelectedText(0);
        if (selection != null && selection.length() != 0) {
            // Delete the selection only, as Backspace does.
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        } else {
            CharSequence text = ic.getTextBeforeCursor(CONTEXT, 0);
            if (text == null) {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
            } else {
                int start = text.length();
                while (start > 0 && blank(text.charAt(start - 1))) start--;
                while (start > 0 && !blank(text.charAt(start - 1))) start--;
                // A token longer than the window can start the window inside a surrogate pair.
                if (start == 0 && text.length() > 0 && Character.isLowSurrogate(text.charAt(0))) start = 1;
                if (start < text.length() && !ic.deleteSurroundingText(text.length() - start, 0)) {
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
                }
            }
        }
        changed(true);
    }

    @Override public void enter() {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null) return;
        undo = null;
        restoredText = null;
        spaceContext = null;
        taps.clear();
        if (automaticSpace != null) {
            if (automaticSpace.fresh()) replace(ic, automaticSpace.before(), " ", "");
            else if (automaticSpace.domain()) joinDomain(ic, automaticSpace, "");
        }
        automaticSpace = null;
        if (!typedWord.isEmpty() && canRemember(before(ic)) && safeFollowing(ic) != null) remember();
        typedWord = "";
        boolean noAction = action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED;
        // Some apps send the message on a hardware Enter, so write the line break as text.
        if (noAction || !ic.performEditorAction(action)) {
            if (multiLine) ic.commitText("\n", 1);
            else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        }
        changed(true);
    }

    // An arrow key at the end of the text would move the focus to another view.
    private static boolean atEdge(InputConnection ic, int direction) {
        CharSequence selection = ic.getSelectedText(0);
        if (selection != null && selection.length() != 0) return false;
        CharSequence ahead = direction > 0 ? ic.getTextAfterCursor(1, 0) : ic.getTextBeforeCursor(1, 0);
        if (ahead == null || ahead.length() != 0) return false;
        CharSequence behind = direction > 0 ? ic.getTextBeforeCursor(1, 0) : ic.getTextAfterCursor(1, 0);
        // Terminals report no text at all but still need the arrow keys.
        return behind != null && behind.length() != 0 || ic.getExtractedText(new ExtractedTextRequest(), 0) != null;
    }

    @Override public void moveCursor(int direction) {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null || (predict && atEdge(ic, direction))) return;
        typedWord = "";
        taps.clear();
        undo = null;
        restoredText = null;
        automaticSpace = null;
        spaceContext = null;
        movingCursor = true;
        main.removeCallbacks(refresh);
        sendDownUpKeyEvents(direction > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
    }

    @Override public void cursorSettled() {
        movingCursor = false;
        if (active) changed(true);
    }

    @Override public void switchKeyboard() {
        getSystemService(InputMethodManager.class).showInputMethodPicker();
    }

    @Override public void doubleSpace() {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null) return;
        String expected = spaceContext;
        // Replace only our first space after a word. The normal replacement
        // guard checks both sides, selection and cursor movement immediately.
        if (!predict || expected == null || expected.length() < 2
                || !Character.isLetterOrDigit(expected.codePointBefore(expected.length() - 1))
                || !replace(ic, expected, " ", ". ")) {
            type(" ");
            return;
        }
        undo = null;
        restoredText = null;
        automaticSpace = new AutoSpace(tail(expected.substring(0, expected.length() - 1) + ". "));
        typedWord = "";
        spaceContext = null;
        changed(true);
    }
}
