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
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class SoorsiService extends InputMethodService implements Keyboard.Listener {
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::refresh;
    private Keyboard board;
    private Prediction model;
    private Preferences prefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener preferencesChanged = (data, key) -> {
        if (board == null) return;
        if ("theme".equals(key)) board.applyTheme(prefs.theme());
        if (Preferences.HEIGHT.equals(key)) board.applyHeight(prefs.heightPercent());
    };
    private Vocabulary personal = Vocabulary.EMPTY;
    private boolean active, correct;
    private int action, capsMode;
    private String offeredFor, suggestedSpace;
    private Undo undo;
    private record Undo(String before, String inserted, String original) {}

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

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (board == null) return;
        active = true;
        undo = null;
        suggestedSpace = null;
        offeredFor = null;
        int type = info.inputType & InputType.TYPE_MASK_CLASS;
        boolean numbers = type == InputType.TYPE_CLASS_NUMBER || type == InputType.TYPE_CLASS_PHONE
                || type == InputType.TYPE_CLASS_DATETIME;
        boolean predict = predictionsAllowed(info);
        personal = predict ? prefs.vocabulary() : Vocabulary.EMPTY;
        correct = predict && prefs.correct();
        capsMode = predict ? info.inputType & (InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_CAP_WORDS) : 0;
        action = (info.imeOptions & EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0
                ? EditorInfo.IME_ACTION_NONE : info.imeOptions & EditorInfo.IME_MASK_ACTION;
        board.start(numbers, predict, action, shouldCapitalize());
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
        undo = null;
        suggestedSpace = null;
        offeredFor = null;
        personal = Vocabulary.EMPTY;
        main.removeCallbacks(refresh);
        if (board != null) board.clearSuggestions();
    }

    @Override public void onDestroy() {
        reset();
        prefs.stopListening(preferencesChanged);
        loader.shutdownNow();
        super.onDestroy();
    }

    @Override public void onUpdateSelection(int oldStart, int oldEnd, int start, int end, int from, int to) {
        super.onUpdateSelection(oldStart, oldEnd, start, end, from, to);
        if (active && start != end) {
            undo = null;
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

    private static String before(InputConnection ic) {
        CharSequence text = ic.getTextBeforeCursor(96, 0);
        return text == null ? null : text.toString();
    }

    private void refresh() {
        if (!active || !board.wantsSuggestions()) return;
        InputConnection ic = getCurrentInputConnection();
        offeredFor = ic == null ? null : before(ic);
        if (offeredFor == null) board.clearSuggestions();
        else board.suggest(model.suggest(Prediction.Context.parse(offeredFor), board.uppercase(), personal));
    }

    private static boolean safeEnd(InputConnection ic) {
        CharSequence selection = ic.getSelectedText(0);
        if (selection != null && selection.length() != 0) return false;
        CharSequence next = ic.getTextAfterCursor(1, 0);
        return next != null && (next.length() == 0 || Character.isWhitespace(next.charAt(0)));
    }

    // Guard both ends. Never replace a selection or a word that has changed since ranking.
    private boolean replace(InputConnection ic, String expected, String original, String replacement) {
        if (!safeEnd(ic) || !expected.endsWith(original) || !expected.equals(before(ic))) return false;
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

    private void changed(boolean checkCaps) {
        offeredFor = null;
        if (checkCaps) board.autoShift(shouldCapitalize());
        requestPredictions();
    }

    @Override public void type(String text) {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null) return;
        undo = null;
        String afterChoice = suggestedSpace;
        suggestedSpace = null;
        if (afterChoice != null && text.length() == 1 && ".,!?;:".contains(text)
                && replace(ic, afterChoice, " ", text)) {
            changed(false);
            return;
        }
        if (text.equals(" ") && correct && board.wantsSuggestions()) {
            String current = before(ic);
            if (current != null) {
                String token = Prediction.Context.parse(current).prefix();
                String fix = Prediction.correction(token, personal);
                int start = current.length() - token.length();
                if (fix != null && (start == 0 || Character.isWhitespace(current.charAt(start - 1)))
                        && replace(ic, current, token, fix + " ")) {
                    String after = current.substring(0, start) + fix + " ";
                    undo = new Undo(after.substring(Math.max(0, after.length() - 96)), fix + " ", token);
                }
            }
        }
        if (undo == null) ic.commitText(text, 1);
        changed(text.equals(" ") || (capsMode & InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) != 0);
    }

    @Override public void choose(String word) {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null || !board.wantsSuggestions() || offeredFor == null || word.isEmpty()) return;
        undo = null;
        Prediction.Context context = Prediction.Context.parse(offeredFor);
        String original = offeredFor;
        if (replace(ic, original, context.prefix(), word + " ")) {
            String after = original.substring(0, original.length() - context.prefix().length()) + word + " ";
            suggestedSpace = after.substring(Math.max(0, after.length() - 96));
            changed(true);
        } else requestPredictions();
    }

    @Override public void backspace() {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null) return;
        suggestedSpace = null;
        Undo last = undo;
        undo = null;
        if (last == null || !replace(ic, last.before, last.inserted, last.original)) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        }
        changed(true);
    }

    @Override public void enter() {
        InputConnection ic = getCurrentInputConnection();
        if (!active || ic == null) return;
        undo = null;
        suggestedSpace = null;
        if (action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED ||
                !ic.performEditorAction(action)) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        }
        changed(true);
    }

    @Override public void moveCursor(int direction) {
        undo = null;
        suggestedSpace = null;
        sendDownUpKeyEvents(direction > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
        changed(true);
    }

    @Override public void switchKeyboard() {
        getSystemService(InputMethodManager.class).showInputMethodPicker();
    }
}
