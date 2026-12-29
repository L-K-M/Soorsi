package ch.lkm.soorsi;

import android.content.SharedPreferences;
import android.content.res.AssetManager;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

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
    private Clips clips;
    private final WordLearner learner = new WordLearner();
    private final WordTaps taps = new WordTaps();
    private String typedWord = "";
    private boolean learningAllowed;
    private final SharedPreferences.OnSharedPreferenceChangeListener preferencesChanged = (data, key) -> {
        if (Preferences.CLIPBOARD.equals(key)) clips.settingChanged();
        if (Preferences.COPYWRAITH_URL.equals(key) || Preferences.COPYWRAITH_PASSWORD.equals(key)) clips.serverChanged();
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
    private boolean active, predict, multiLine, movingCursor, deleting;
    // Terminals and games take raw keys. Ctrl+Z would suspend a program there.
    private boolean raw;
    private int action, capsMode;
    private String offeredFor, restoredText;
    // What the last suggest() run saw. The editor repeats the selection update
    // after every keystroke; the duplicate refresh compares against this first.
    private boolean offeredRevisiting, offeredUpper, offeredSplit;
    private Vocabulary offeredVocabulary;
    private Prediction offeredModel;
    private boolean revisiting;
    private WordEdit wordEdit;
    private Slip slip;
    private String offeredSlip;
    private static final int MAX_WORD = 40;
    private static final int MAX_LEARNED_COUNT = 512;
    // Held Backspace repeats from 64 ms down to 28 ms. Each deletion used to ask the editor for
    // its capitalisation and its text. During a burst only the Delete keys go out. One round of
    // questions follows when the hold ends, or after a pause when no end is reported.
    private static final long DELETE_BURST_MS = 100, DELETE_PAUSE_MS = 120;
    private long lastDelete;
    private boolean settling;
    private final Runnable settle = this::settled;

    // The editor may move the cursor or change either half of the word while
    // the suggestion strip is on screen. Check the snapshot again before editing.
    private record WordEdit(String left, String selected, String right, String after) {
        boolean unchanged(InputConnection ic) {
            CharSequence selection = ic.getSelectedText(0);
            CharSequence next = ic.getTextAfterCursor(MAX_WORD + 1, 0);
            return selected.equals(selection == null ? "" : selection.toString())
                    && next != null && after.contentEquals(next);
        }
    }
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
    // Word deletion can leave an empty or very short left context. The optional
    // deletion guard therefore remembers the pre-delete left window and the bounded
    // right window, so restoring can verify the same logical cursor position.
    private record DeletionContext(String before, String after, boolean exactAfter) {}
    private record Undo(String before, String inserted, String original, boolean typed,
                        DeletionContext deletion) {
        Undo(String before, String inserted, String original, boolean typed) {
            this(before, inserted, original, typed, null);
        }
    }

    // Track only a single recent digit, comma, period or apostrophe. An explicit
    // space ends the candidate. A gap inserted by Soorsi belongs to the original.
    private record Slip(String before, String left, char hit, boolean gap, String right,
                        List<SwissKeys.Neighbour> letters) {
        String literal() { return left + hit + (gap ? " " : "") + right; }

        Slip extend(String text) {
            if (text.length() != 1 || !Character.isLetter(text.charAt(0))
                    || left.length() + right.length() >= MAX_WORD - 1) return null;
            return new Slip(before, left, hit, gap, right + text, letters);
        }
    }

    private String slipCorrection(String text) {
        if (slip == null || !text.equals(tail(slip.before + slip.right))) return null;
        String right = slip.right;
        // A mistaken full stop can also have turned on sentence capitalization.
        if (slip.gap && slip.hit == '.' && !right.isEmpty() && (capsMode & InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) != 0) {
            right = Character.toLowerCase(right.charAt(0)) + right.substring(1);
        }
        String prior = text.substring(0, text.length() - slip.literal().length());
        return model.nonLetterCorrection(Prediction.Context.parse(prior), slip.left, slip.hit, right, slip.letters, personal);
    }

    private void trackSlip(String prior, String text, boolean committed, List<SwissKeys.Neighbour> nearby) {
        Slip previous = slip;
        slip = null;
        if (!predict || !board.wantsSuggestions() || undo != null) return;
        if (committed && previous != null && text.length() == 1 && Character.isLetter(text.charAt(0))) {
            slip = previous.extend(text);
            return;
        }
        if (prior == null || text.length() != 1 || "1234567890.,'".indexOf(text.charAt(0)) < 0) return;
        boolean gap = !committed && automaticSpace != null && automaticSpace.fresh();
        if (!committed && !gap) return;
        String left = Prediction.Context.parse(prior).prefix();
        int start = prior.length() - left.length();
        if (left.length() >= MAX_WORD || start > 0 && !Character.isWhitespace(prior.charAt(start - 1))
                || !left.chars().allMatch(Character::isLetter)) return;
        char hit = text.charAt(0);
        slip = new Slip(tail(prior + text + (gap ? " " : "")), left, hit, gap, "",
                board.nearbyLetters(hit, nearby));
    }

    private void reloadVocabulary() {
        if (!active || !predict) return;
        personal = prefs.vocabulary();
        requestPredictions();
    }

    @Override public void onCreate() {
        super.onCreate();
        prefs = new Preferences(this);
        prefs.listen(preferencesChanged);
        clips = new Clips(this, prefs, this::clipsChanged, this::clipsArrived);
        clips.start();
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
        board = new Keyboard(this, this, clips);
        return board;
    }

    private void clipsChanged() {
        if (board == null) return;
        board.setEditing(!raw, clips.available());
        board.refreshClips();
    }

    private void clipsArrived() {
        if (board != null) board.clipsArrived();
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

    // Fields that hide what you type, or ask keyboards not to remember it.
    private static boolean confidential(EditorInfo info) {
        int variation = info.inputType & InputType.TYPE_MASK_VARIATION;
        return (info.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
                || switch (info.inputType & InputType.TYPE_MASK_CLASS) {
                    case InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                            || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                            || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
                    case InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD;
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
        // A round that a held Backspace left pending belongs to the field as it was. The
        // restart asks for the strip and the capitals itself.
        main.removeCallbacks(settle);
        settling = false;
        Field next = Field.of(info);
        // Apps restart input while you type, e.g. after adding a mention. Keep the symbols, Caps Lock and undo.
        InputConnection ic = getCurrentInputConnection();
        // Anonymous web inputs can report identical EditorInfo for two different fields.
        boolean same = restarting && active && board.started() && next.equals(field)
                && info.fieldId > 0 && ic != null && ic == fieldConnection
                && (info.inputType & InputType.TYPE_MASK_VARIATION) != InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT;
        // "Learned …" over a password would look as if Soorsi had learned that.
        if (confidential(info)) board.clearNotice();
        spaceContext = null;
        movingCursor = false;
        deleting = false;
        fieldConnection = ic;
        field = next;
        active = true;
        slip = null;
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
        wordEdit = null;
        offeredSlip = null;
        revisiting = false;
        int type = info.inputType & InputType.TYPE_MASK_CLASS;
        boolean numbers = type == InputType.TYPE_CLASS_NUMBER || type == InputType.TYPE_CLASS_PHONE
                || type == InputType.TYPE_CLASS_DATETIME;
        predict = predictionsAllowed(info);
        personal = predict ? prefs.vocabulary() : Vocabulary.EMPTY;
        capsMode = capsAllowed(info) ? info.inputType & (InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_CAP_WORDS) : 0;
        boolean enterOnly = (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0;
        action = enterOnly ? EditorInfo.IME_ACTION_NONE
                : info.actionLabel != null ? info.actionId : info.imeOptions & EditorInfo.IME_MASK_ACTION;
        learningAllowed = predict && (info.inputType & InputType.TYPE_MASK_VARIATION) != InputType.TYPE_TEXT_VARIATION_FILTER
                && (info.imeOptions & EditorInfo.IME_MASK_ACTION) != EditorInfo.IME_ACTION_SEARCH;
        multiLine = type == InputType.TYPE_CLASS_TEXT && (info.inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0;
        if (same) board.autoShift(shouldCapitalize());
        else board.start(numbers, predict, action, shouldCapitalize(), addressKey(info));
        raw = type == InputType.TYPE_NULL;
        board.setSelection(info.initialSelStart != info.initialSelEnd);
        board.setEditing(!raw, clips.available());
        board.setLineNavigation(multiLine && predict);
        board.updateAction(action, enterOnly ? null : info.actionLabel);
        requestPredictions();
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        clips.watch(false);
        reset();
        super.onFinishInputView(finishingInput);
    }

    // This follows the field, not the keyboard, which can be hidden while you copy from the field.
    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        clips.pause(confidential(info));
    }

    @Override public void onFinishInput() {
        clips.pause(false);
        reset();
        super.onFinishInput();
    }

    // An edit elsewhere, or by another route, ends everything that hangs on the last keystrokes.
    private void forgetTyping() {
        slip = null;
        typedWord = "";
        taps.clear();
        undo = null;
        restoredText = null;
        automaticSpace = null;
        spaceContext = null;
    }

    private void reset() {
        active = false;
        field = null;
        movingCursor = false;
        deleting = false;
        fieldConnection = null;
        learningAllowed = false;
        forgetTyping();
        offeredFor = null;
        wordEdit = null;
        offeredSlip = null;
        revisiting = false;
        personal = Vocabulary.EMPTY;
        main.removeCallbacks(refresh);
        main.removeCallbacks(settle);
        settling = false;
        if (board != null) {
            board.cancelGesture();
            board.clearSuggestions();
        }
    }

    @Override public void onDestroy() {
        reset();
        learner.clear();
        prefs.stopListening(preferencesChanged);
        clips.stop();
        loader.shutdownNow();
        super.onDestroy();
    }

    @Override public void onUpdateSelection(int oldStart, int oldEnd, int start, int end, int from, int to) {
        super.onUpdateSelection(oldStart, oldEnd, start, end, from, to);
        if (active) board.setSelection(start != end);
        // Refresh once on release, including when a drag is extending a selection.
        if (movingCursor) return;
        boolean deleted = deleting;
        deleting = false;
        // The capitalisation of a burst of deletions arrives with the refresh after it.
        if (active && capsMode != 0 && !(deleted && settling)) board.followCursor(shouldCapitalize());
        // A deletion is not a revisit. The selection update of a Backspace looks
        // exactly like a deliberate step to the left, but the writer is still
        // typing the word, so it keeps its completions and its tap evidence.
        revisiting = wordEdit != null || start != end || start < oldStart || start > oldStart + 1;
        if (deleted && start == end && start == oldStart - 1) revisiting = wordEdit != null;
        if (active && start != end) {
            forgetTyping();
            offeredFor = null;
            wordEdit = null;
            board.clearSuggestions();
            main.removeCallbacks(refresh);
            if (Math.abs(end - start) > MAX_WORD) return;
        }
        requestPredictions();
    }

    private boolean shouldCapitalize() {
        InputConnection ic = getCurrentInputConnection();
        return capsMode != 0 && ic != null && ic.getCursorCapsMode(capsMode) != 0;
    }

    @Override public void requestPredictions() {
        main.removeCallbacks(refresh);
        // A burst of deletions brings its own refresh when it ends.
        if (settling) return;
        if (active && board.wantsSuggestions() && model != null) main.post(refresh);
    }

    private static final int CONTEXT = 96;
    // docs/guide.md promises never to request more than this much text after the cursor.
    private static final int AFTER_CONTEXT = MAX_WORD + 1;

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

    private static String canonicalWindow(CharSequence text) {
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

    private static String before(InputConnection ic) {
        return canonicalWindow(ic.getTextBeforeCursor(CONTEXT, 0));
    }

    private void refresh() {
        if (!active || !board.wantsSuggestions() || model == null) return;
        InputConnection ic = getCurrentInputConnection();
        String text = ic == null ? null : before(ic);
        // Completions often get a duplicate selection callback after typing. A
        // replacement also depends on the selection and the text to the right:
        // collapsing a selection at its start leaves all the left context intact.
        if (wordEdit == null && text != null && text.equals(offeredFor) && board.uppercase() == offeredUpper
                && board.split() == offeredSplit && personal == offeredVocabulary && model == offeredModel
                && (revisiting == offeredRevisiting
                || Prediction.Context.parse(text).prefix().isEmpty())) return;
        suggest(text, false);
    }

    private void suggest(String text, boolean checkedBoundary) {
        InputConnection ic = getCurrentInputConnection();
        offeredRevisiting = revisiting;
        offeredUpper = board.uppercase();
        offeredSplit = board.split();
        offeredVocabulary = personal;
        offeredModel = model;
        wordEdit = null;
        offeredSlip = null;
        CharSequence selected = checkedBoundary || ic == null ? null : ic.getSelectedText(0);
        CharSequence next = checkedBoundary ? "" : ic == null ? null : ic.getTextAfterCursor(MAX_WORD + 1, 0);
        boolean selection = selected != null && selected.length() > 0;
        if (text != null && next != null && (selection || continuesWord(next)
                || revisiting && !Prediction.Context.parse(text).prefix().isEmpty())) {
            taps.clear();
            if (offerWordEdit(text, selection ? selected.toString() : "", next.toString())) return;
            offeredFor = null;
            board.clearSuggestions();
        } else if (text == null || next == null) {
            offeredFor = null;
            taps.clear();
            board.clearSuggestions();
        } else {
            Prediction.Context context = Prediction.Context.parse(text).onLayout(board.split());
            var alternatives = tapAlternatives(text, context);
            offeredFor = text;
            String fix = slipCorrection(text);
            if (fix != null) {
                offeredSlip = slip.literal();
                board.suggest(new String[]{fix, "", ""});
            } else board.suggest(model.suggest(context, board.uppercase(), personal, alternatives));
        }
    }

    private boolean offerWordEdit(String text, String selected, String after) {
        if (selected.length() > MAX_WORD) return false;
        String window = text + selected + after;
        int cursor = text.length(), anchor = cursor + selected.length();
        int start = cursor, end = anchor;
        while (start > 0) {
            int base = Prediction.Context.baseStart(window, start);
            if (!wordPart(window.codePointAt(base))) break;
            start = base;
        }
        while (end < window.length()) {
            int c = window.codePointAt(end);
            if (!wordPart(c) && !(end > start && Prediction.Context.mark(c))) break;
            end += Character.charCount(c);
        }
        // Keep quotation marks around a word, but include apostrophes inside it.
        while (start < end && quote(window.charAt(start))) start++;
        while (end > start && quote(window.charAt(end - 1))) end--;
        if (start >= end || end - start > MAX_WORD || start > cursor || end < anchor) return false;
        if (!selected.isEmpty() && (start != cursor || end != anchor
                || !wordPart(selected.codePointAt(0))
                || !selected.codePoints().allMatch(c -> wordPart(c) || Prediction.Context.mark(c)))) {
            return false;
        }
        String word = window.substring(start, end);
        Prediction.Context prior = Prediction.Context.parse(window.substring(0, start));
        String[] choices;
        int digit = -1;
        for (int i = 0; i < word.length(); ++i) {
            if (!Character.isDigit(word.charAt(i))) continue;
            if (digit >= 0) return false;
            digit = i;
        }
        if (digit >= 0) {
            char hit = word.charAt(digit);
            String fix = model.nonLetterCorrection(prior, word.substring(0, digit), hit, word.substring(digit + 1),
                    board.nearbyLetters(hit, Collections.emptyList()), personal);
            if (fix == null) return false;
            choices = new String[]{fix, "", ""};
        } else {
            choices = model.replacements(new Prediction.Context(prior.older(), prior.previous(), word), personal);
        }
        wordEdit = new WordEdit(text.substring(start), selected, window.substring(anchor, end), after);
        offeredFor = text;
        board.suggest(choices);
        return true;
    }

    private static boolean quote(char c) { return c == '\'' || c == '’'; }

    private static boolean wordPart(int c) { return Prediction.Context.word(c) || Character.isDigit(c); }

    private NavigableMap<String, Integer> tapAlternatives(String text, Prediction.Context context) {
        // The cursor can move to another copy of the word before the next refresh.
        if (offeredFor != null && !offeredFor.equals(text)) taps.clear();
        return taps.alternatives(context.prefix());
    }

    // null means a selection or an editor that can't supply context.
    private static CharSequence following(InputConnection ic) {
        CharSequence selection = ic.getSelectedText(0);
        if (selection != null && selection.length() != 0) return null;
        return ic.getTextAfterCursor(2, 0); // one code point can span two UTF-16 units
    }

    private static boolean continuesWord(CharSequence next) {
        if (next.length() == 0) return false;
        int c = Character.codePointAt(next, 0);
        return Character.isLetterOrDigit(c) || Prediction.Context.mark(c) || c == '\'' || c == '’';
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

    // Both ends of an edit are verified against the editor before anything is
    // replaced. The expected context never runs longer than the 96-unit window,
    // but a replacement that shortened the text leaves it shorter: what was cut
    // from its start is text that was already there, so compare by suffix then.
    private static boolean sameContext(InputConnection ic, String expected) {
        String window = before(ic);
        return window != null && window.length() >= expected.length()
                && (window.length() == expected.length() ? expected.equals(window)
                : window.endsWith(expected));
    }

    private static String afterWindow(InputConnection ic) {
        CharSequence text = ic.getTextAfterCursor(AFTER_CONTEXT, 0);
        return text == null ? null : text.toString();
    }

    // A deletion insert is valid only at the same logical cursor position. Virtually
    // putting the removed text back must reproduce the same rolling pre-delete window;
    // this works both at the start of a short document and after a long prefix, where
    // older text legitimately enters the post-delete window. The right side is checked
    // exactly when its window reached the end and by prefix when more text can follow.
    private static boolean sameDeletionContext(InputConnection ic, Undo last) {
        DeletionContext guard = last.deletion();
        CharSequence selection = ic.getSelectedText(0);
        String window = before(ic), after = afterWindow(ic);
        if ((selection != null && selection.length() != 0) || window == null || after == null) return false;
        boolean left = tail(window + last.original).equals(guard.before());
        boolean right = guard.exactAfter() ? after.equals(guard.after()) : after.startsWith(guard.after());
        return left && right;
    }

    private boolean restore(InputConnection ic, Undo last) {
        if (last.deletion() != null) {
            return sameDeletionContext(ic, last) && ic.commitText(last.original, 1);
        }
        return replace(ic, last.before, last.inserted, last.original);
    }

    private static boolean swap(InputConnection ic, String expected, String original, String replacement) {
        return swap(ic, expected, original, "", replacement);
    }

    private static boolean swap(InputConnection ic, String expected, String original, String right, String replacement) {
        if (!expected.endsWith(original) || !sameContext(ic, expected)) return false;
        ic.beginBatchEdit();
        try {
            boolean delete = !original.isEmpty() || !right.isEmpty();
            if (delete && !ic.deleteSurroundingText(original.length(), right.length())) return false;
            if (ic.commitText(replacement, 1)) return true;
            if (delete) ic.commitText(original + right, 1);
            return false;
        } finally {
            ic.endBatchEdit();
        }
    }

    private void changed(boolean checkCaps) { changed(checkCaps, null, false); }

    // A boundary edit at a verified cursor leaves the text to its right unchanged.
    // Reuse the result for display only. A later replacement still verifies both ends.
    private void changed(boolean checkCaps, String after, boolean checkedBoundary) {
        main.removeCallbacks(settle);
        settling = false;
        offeredFor = null;
        wordEdit = null;
        offeredSlip = null;
        revisiting = false;
        if (checkCaps) board.autoShift(shouldCapitalize());
        main.removeCallbacks(refresh);
        if (!active || !board.wantsSuggestions() || model == null) return;
        if (after == null) main.post(refresh);
        else suggest(after, checkedBoundary);
    }

    private boolean followSpace(InputConnection ic, AutoSpace pending, String text) {
        if (!pending.fresh()) {
            if (text.equals("@")) return joinEmail(ic, pending);
            if (text.equals(".") && pending.abbreviation()) {
                if (!join(ic, pending, Prediction.lower(pending.suffix()), text)) return false;
                if (automaticSpace != null) automaticSpace = pending.afterAbbreviation(automaticSpace.before());
                return true;
            }
            if (!pending.domain() || !(text.equals(" ") || text.equals("/") || text.equals("?")
                    || text.equals(")") || AutoSpace.closesDomain(text))) return false;
            return joinDomain(ic, pending, text);
        }
        String expected = pending.before();
        if (text.equals(" ")) return safeFollowing(ic) != null && sameContext(ic, expected);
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
        return join(ic, pending, pending.suffix(), text);
    }

    // Closes the automatic gap in front of the suffix and adds the mark that ended it.
    private boolean join(InputConnection ic, AutoSpace pending, String suffix, String text) {
        String expected = tail(pending.before() + pending.suffix());
        String original = " " + pending.suffix();
        String inserted = suffix + text;
        boolean spaced = AutoSpace.closesDomain(text) && prefs.autoSpace();
        String committed = replaceAtBoundary(ic, expected, original, inserted, spaced);
        if (committed == null) return false;
        String after = tail(expected.substring(0, expected.length() - original.length()) + committed);
        if (!text.isEmpty()) undo = new Undo(after, committed, original, false);
        if (spaced && committed.endsWith(" ")) automaticSpace = new AutoSpace(after);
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
        return count == null ? !personal.protectedSpelling(key) : count < MAX_LEARNED_COUNT;
    }

    private void remember() {
        String key = Prediction.lower(typedWord);
        // Read fresh from prefs, not the personal snapshot, which is only refreshed
        // asynchronously when the preference listener fires. Within one typing session
        // the snapshot can lag behind saves made by this very method.
        Map<String, Integer> saved = prefs.learned();
        int count = saved.getOrDefault(key, 0);
        if (count >= MAX_LEARNED_COUNT) return;
        boolean learned = count > 0;
        if (!learned && !learner.record(typedWord)) return;
        saved.merge(key, learned ? 1 : WordLearner.USES, Integer::sum);
        prefs.saveLearned(saved);
        // Say so once, so that nothing is learned behind the writer's back.
        if (!learned) board.notice(getString(R.string.learned_word, typedWord));
    }

    private boolean finishWord(InputConnection ic, String text, boolean mark, AutoSpace pending, String current) {
        boolean correct = model != null && prefs.correct();
        boolean space = mark && prefs.autoSpace();
        if (!correct && !space && typedWord.isEmpty()) return false;
        if (current == null || current.isEmpty()) return false;
        Prediction.Context context = correct ? Prediction.Context.parse(current).onLayout(board.split()) : null;
        String token = context == null ? "" : context.prefix();
        String fix = correct && !current.equals(restoredText) ? slipCorrection(current) : null;
        if (fix != null) token = slip.literal();
        int start = current.length() - token.length();
        if (fix == null && context != null && !current.equals(restoredText)
                && (start == 0 || Character.isWhitespace(current.charAt(start - 1)))) {
            fix = model.correction(context, personal, tapAlternatives(current, context));
        }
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
        } else if (!handled && predict && text.length() == 1 && "1234567890'".contains(text)) {
            prior = before(ic);
        }
        restoredText = null;
        boolean committed = !handled && ic.commitText(text, 1);
        if (predict && committed) taps.append(text, nearby);
        else taps.clear();
        if (committed && pending != null) automaticSpace = pending.extend(text);
        trackSlip(prior, text, committed, nearby);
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
                || offeredFor == null || !offeredFor.equals(before(ic))
                || wordEdit != null && !wordEdit.unchanged(ic)) return;
        prefs.change(word, true);
        board.notice(getString(R.string.saved_word, word));
    }

    @Override public void choose(String word) {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null || !board.wantsSuggestions() || offeredFor == null || word.isEmpty()) return;
        undo = null;
        restoredText = null;
        typedWord = "";
        taps.clear();
        slip = null;
        spaceContext = null;
        if (wordEdit != null) {
            WordEdit edit = wordEdit;
            if (edit.unchanged(ic) && swap(ic, offeredFor, edit.left, edit.right, word)) {
                automaticSpace = null;
                changed(true);
            } else requestPredictions();
            return;
        }
        String token = offeredSlip != null ? offeredSlip : Prediction.Context.parse(offeredFor).prefix();
        String original = offeredFor;
        CharSequence next = following(ic);
        // A line break still gets a space, so that you can carry on with that line.
        boolean space = next != null && (next.length() == 0 || next.charAt(0) == '\n');
        String inserted = space ? word + " " : word;
        if (next != null && !continuesWord(next) && swap(ic, original, token, inserted)) {
            String after = tail(original.substring(0, original.length() - token.length()) + inserted);
            automaticSpace = space ? new AutoSpace(after) : null;
            // A tapped correction can be taken back with Backspace, exactly like an automatic
            // one. A completion keeps the letters that were typed, so its space alone goes.
            if (!Prediction.lower(word).startsWith(Prediction.lower(token))) {
                undo = new Undo(after, inserted, token, false);
            }
            changed(true, after, true);
        } else requestPredictions();
    }

    // A selection deletion does not undo a word boundary before the selection.
    private void undoBoundaryLearning(InputConnection ic) {
        CharSequence selection = ic.getSelectedText(0);
        if (selection != null && selection.length() != 0) return;
        String text = before(ic);
        if (text == null || text.isEmpty()) return;
        int end = text.length() - 1;
        if (Character.isWhitespace(text.charAt(end)) || AutoSpace.punctuation(text.substring(end))) {
            learner.unrecord(Prediction.Context.parse(text.substring(0, end)).prefix());
        }
    }

    @Override public void backspace() { backspace(false); }

    @Override public void backspace(boolean repeating) {
        slip = null;
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null) return;
        deleting = true;
        Undo last = undo;
        undo = null;
        AutoSpace pending = automaticSpace;
        boolean partialDomain = pending != null && !pending.fresh()
                && tail(pending.before() + pending.suffix()).equals(before(ic));
        boolean restored = last != null ? restore(ic, last)
                : automaticSpace != null && automaticSpace.fresh() && replace(ic, automaticSpace.before(), " ", "");
        // The next space or mark must let the user keep the spelling they just restored.
        restoredText = restored && last != null ? before(ic) : null;
        if (restored) taps.clear();
        else taps.backspace();
        if (restored) typedWord = last != null && last.typed && learning() ? last.original : "";
        else if (!typedWord.isEmpty()) typedWord = typedWord.substring(0, typedWord.length() - 1);
        automaticSpace = null;
        spaceContext = null;
        boolean burst = false;
        if (!restored) {
            if (learning() && learner.hasPendingWords()) undoBoundaryLearning(ic);
            // Decided before the editor hears of the deletion, because its selection update
            // belongs to the burst too.
            burst = repeating && SystemClock.uptimeMillis() - lastDelete < DELETE_BURST_MS;
            if (burst) defer();
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
            if (partialDomain) automaticSpace = pending.shortened();
            lastDelete = SystemClock.uptimeMillis();
        }
        if (!burst) changed(true);
    }

    // Wait for the hold to end before asking the editor anything again. The strip keeps what
    // it shows; a tap on it still checks the editor before changing a word.
    private void defer() {
        main.removeCallbacks(refresh);
        main.removeCallbacks(settle);
        settling = true;
        main.postDelayed(settle, DELETE_PAUSE_MS);
    }

    // The key reports how its gesture ended, so a hold normally ends here and not with the
    // timeout. Nothing lags behind the release: a Shift tapped next stays on, and the next key
    // sees the current capitals.
    @Override public void backspaceEnded() {
        main.removeCallbacks(settle);
        settled();
    }

    // One round of questions for the whole burst. The capitalisation follows the cursor as a
    // late selection update does, so it never overrides a tap on Shift, and the double tap that
    // locks Caps keeps its window. A spacebar drag in progress waits for its release.
    private void settled() {
        if (!settling || movingCursor) return;
        settling = false;
        offeredFor = null;
        wordEdit = null;
        offeredSlip = null;
        revisiting = false;
        board.followCursor(shouldCapitalize());
        requestPredictions();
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
        forgetTyping();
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
                if (start < text.length()) {
                    String removed = text.subSequence(start, text.length()).toString();
                    if (!ic.deleteSurroundingText(text.length() - start, 0)) {
                        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
                    } else {
                        String right = afterWindow(ic);
                        if (right != null) {
                            String after = tail(text.subSequence(0, start).toString());
                            undo = new Undo(after, "", removed, false,
                                    new DeletionContext(canonicalWindow(text), right, right.length() < AFTER_CONTEXT));
                        }
                    }
                }
            }
        }
        changed(true);
    }

    @Override public void enter() {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null) return;
        undo = null;
        spaceContext = null;
        if (automaticSpace != null) {
            if (automaticSpace.fresh()) replace(ic, automaticSpace.before(), " ", "");
            else if (automaticSpace.domain()) joinDomain(ic, automaticSpace, "");
        }
        automaticSpace = null;
        boolean noAction = action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED;
        // A line break written as text ends the word like a space does, so the last
        // word can still be corrected here, with its tap evidence and its tracked
        // non-letter slip still in place. Fields with their own action (Send, Go,
        // Search, Done) and restricted fields never rewrite the word. A restored or
        // pasted ending stays protected, as with Space: restoredText is only cleared
        // after finishWord has seen it, like type() does.
        boolean handled = predict && noAction && multiLine && finishWord(ic, "\n", false, null, before(ic));
        slip = null;
        restoredText = null;
        if (handled) {
            taps.clear();
            typedWord = "";
            changed(true);
            return;
        }
        taps.clear();
        if (!typedWord.isEmpty() && canRemember(before(ic)) && safeFollowing(ic) != null) remember();
        typedWord = "";
        // Some apps send the message on a hardware Enter, so write the line break as text.
        if (noAction || !ic.performEditorAction(action)) {
            if (multiLine) ic.commitText("\n", 1);
            else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        }
        changed(true);
    }

    private static final int SHIFT = KeyEvent.META_SHIFT_ON | KeyEvent.META_SHIFT_LEFT_ON;
    private static final int CTRL = KeyEvent.META_CTRL_ON | KeyEvent.META_CTRL_LEFT_ON;

    // Without these flags Android leaves touch mode and draws a focus ring around a key.
    private static KeyEvent softKey(int code, int meta) {
        long now = SystemClock.uptimeMillis();
        return new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0,
                KeyEvent.FLAG_SOFT_KEYBOARD | KeyEvent.FLAG_KEEP_TOUCH_MODE);
    }

    private static void press(InputConnection ic, KeyEvent down) {
        ic.sendKeyEvent(down);
        ic.sendKeyEvent(KeyEvent.changeAction(down, KeyEvent.ACTION_UP));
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

    @Override public void arrow(int code, boolean select) {
        boolean vertical = code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN;
        if (vertical && (!multiLine || !predict)) return;
        int direction = code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1;
        slip = null;
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null || (predict && atEdge(ic, direction))) return;
        forgetTyping();
        movingCursor = true;
        main.removeCallbacks(refresh);
        if (!select) {
            sendDownUpKeyEvents(code);
            return;
        }
        // The editor knows its grapheme boundaries, text direction and selection anchor.
        // Keep Shift local to each arrow pair so cancellation cannot leave it held.
        KeyEvent shift = softKey(KeyEvent.KEYCODE_SHIFT_LEFT, 0);
        ic.sendKeyEvent(shift);
        try {
            press(ic, softKey(code, SHIFT));
        } finally {
            ic.sendKeyEvent(KeyEvent.changeAction(shift, KeyEvent.ACTION_UP));
        }
    }

    @Override public void cursorSettled() {
        movingCursor = false;
        if (active) changed(true);
    }

    @Override public void edit(Keyboard.Edit action) {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null || raw && action != Keyboard.Edit.PASTE) return;
        forgetTyping();
        switch (action) {
            // Shortcuts, because they work in ordinary text fields as well as in Chrome.
            case UNDO -> press(ic, softKey(KeyEvent.KEYCODE_Z, CTRL));
            case REDO -> press(ic, softKey(KeyEvent.KEYCODE_Z, CTRL | SHIFT));
            case SELECT_ALL -> ic.performContextMenuAction(android.R.id.selectAll);
            case CUT -> ic.performContextMenuAction(android.R.id.cut);
            case COPY -> ic.performContextMenuAction(android.R.id.copy);
            case PASTE -> {
                // The app reads the clipboard itself, so pictures, formatting and private copies work.
                // A terminal ignores that request and gets the text instead.
                String text = raw ? clips.text() : null;
                if (text != null) ic.commitText(text, 1);
                else ic.performContextMenuAction(android.R.id.paste);
                keepPasted(ic);
            }
        }
        changed(true);
    }

    @Override public void paste(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null) return;
        forgetTyping();
        ic.commitText(text, 1);
        keepPasted(ic);
        changed(true);
    }

    // The next space must not correct the end of a pasted code or name.
    private void keepPasted(InputConnection ic) {
        if (predict) restoredText = before(ic);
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
