package ch.lkm.soorsi;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.util.TypedValue;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import ch.lkm.soorsi.KeyArt.Face;
import ch.lkm.soorsi.Preferences.Size;

final class Keyboard extends LinearLayout {
    interface Listener {
        void type(String text);
        default void type(String text, List<SwissKeys.Neighbour> nearby) { type(text); }
        void backspace();
        // The held key repeating. It may put work off that a deliberate tap does at once.
        default void backspace(boolean repeating) { backspace(); }
        // The gesture that repeated Backspace has ended: it was released, cancelled or taken over.
        default void backspaceEnded() {}
        void deleteWord();
        void enter();
        void choose(String word);
        void saveWord(String word);
        void switchKeyboard();
        void arrow(int code, boolean select);
        default void moveCursor(int direction) {
            arrow(direction > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT, false);
        }
        void cursorSettled();
        void requestPredictions();
        void doubleSpace();
        void edit(Edit action);
        void paste(String text);
    }

    enum Edit {
        UNDO(R.string.undo_edit, R.drawable.undo),
        REDO(R.string.redo_edit, R.drawable.redo),
        SELECT_ALL(R.string.select_all, R.drawable.select_all),
        CUT(R.string.cut, R.drawable.cut),
        COPY(R.string.copy, R.drawable.copy),
        PASTE(R.string.paste, R.drawable.paste);

        final int label, icon;

        Edit(int label, int icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    private static final long SETTLE = 250;
    private static final int NOTICE_MS = 2500;
    private enum Layer { ABC, SYMBOLS, MORE, NUMBER, CLIPBOARD }
    private static final int CURSOR_STEP_DP = 14;
    static final int SPLIT_WIDTH_DP = 600;
    private static final int HALF_WIDTH_DP = 264;
    // A split half must still hold the wider half of an 11-key row (6 keys) at
    // 40 dp each, beside the minimum gap, or the custom spacing made it too tight.
    private static final int MIN_GAP_DP = 48, MIN_KEY_DP = 40, MAX_KEYS_PER_HALF = 6;
    // Both the text layers and the number pad split four rows. On the text layers the
    // spacebar crosses the gap in a fifth row underneath.
    private static final int SPLIT_ROWS = 4;
    private static final float SPACE_WEIGHT = 4.4f, SPACE_RIGHT_WEIGHT = 3.4f;
    private static final int MIN_ROW_DP = 28, MIN_DIGIT_DP = 26, MIN_SUGGESTION_DP = 36;
    private final Listener listener;
    private final Paint focusRing = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Clips clips;
    private final Key[] suggestions = new Key[3];
    private final Key[] edits = new Key[Edit.values().length];
    private final Key clipboard;
    private ClipPanel panel;
    private final List<Key> letters = new ArrayList<>();
    private int rowHeight, digitHeight, suggestionHeight, maxHeight, heightPercent;
    private int leftSpacing, rightSpacing, bottomSpacing;
    // How much of the bottom the system bar covers. The keys stay above it.
    private int systemBar;
    private KeyArt art;
    private final LinearLayout bar;
    private final SplitPad pad;
    private Layer layer;
    private Key shiftKey, enterKey, spaceKey, held;
    // Latest point of the held finger, in case another key commits it before ACTION_UP.
    private float heldX, heldY;
    private boolean upper, locked, predict, chosenShift, numbers;
    // Shift as it was before a slide turned it on, for a gesture that ends without its letter.
    private boolean slideShift, slideChosen;
    private long slideLast;
    // What the editing actions can do in this field right now.
    private boolean selected, pasteable, editable;
    private KeyArt.Strip strip = KeyArt.Strip.WORDS;
    private boolean haptic;
    private boolean split;
    // Cache the last applied split geometry so onMeasure can skip redundant
    // splitRow calls when neither the gap nor the layer changed.
    private int lastSplitGap = -1;
    private Layer lastSplitLayer;
    private int action;
    private String actionLabel;
    private String comma = ",";
    private String notice;
    private final Runnable endNotice = this::clearNotice;
    private long lastShift, lastSpace;

    Keyboard(Context context, Listener listener, Clips clips) {
        super(context);
        this.listener = listener;
        this.clips = clips;
        focusRing.setStyle(Paint.Style.STROKE);
        focusRing.setStrokeWidth(dp(2));
        Preferences prefs = new Preferences(context);
        haptic = prefs.haptic();
        art = new KeyArt(context, prefs.theme());
        setOrientation(VERTICAL);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        setBackgroundColor(art.background);
        setWillNotDraw(false);
        applySpacing(prefs);
        // The last child overlays only the gap. Android can route a second thumb
        // to another key even while the first thumb is still on the pad.
        pad = new SplitPad(context);
        pad.setVisibility(GONE);
        addView(pad, new LayoutParams(0, 0));
        bar = row(0);
        applyHeight(prefs.heightPercent());
        clipboard = key(bar, "", 0, Face.WORD, 16);
        clipboard.getLayoutParams().width = dp(KeyArt.TOOLS);
        clipboard.icon(R.drawable.clipboard);
        clipboard.command(R.string.clipboard, () -> {
            if (layer == Layer.CLIPBOARD) closeClipboard();
            else show(Layer.CLIPBOARD, R.string.clipboard);
        });
        clipboard.setHapticFeedbackEnabled(haptic);
        clipboard.setOnLongClickListener(v -> {
            listener.edit(Edit.PASTE);
            return true;
        });
        clipboard.action(AccessibilityNodeInfo.ACTION_LONG_CLICK, R.string.paste, () -> listener.edit(Edit.PASTE));
        for (int i = 0; i < suggestions.length; ++i) {
            Key k = key(bar, "", 1, Face.WORD, 16);
            k.setLongClickable(true);
            k.setHapticFeedbackEnabled(haptic);
            // Keep the typed start and the telling end of a long compound.
            k.setEllipsize(TextUtils.TruncateAt.MIDDLE);

            k.setOnClickListener(v -> listener.choose(k.getText().toString()));
            k.setOnLongClickListener(v -> {
                listener.saveWord(k.getText().toString());
                return true;
            });
            suggestions[i] = k;
        }
        for (Edit edit : Edit.values()) {
            Key k = key(bar, "", 1, Face.WORD, 16);
            k.icon(edit.icon);
            k.command(edit.label, () -> listener.edit(edit));
            edits[edit.ordinal()] = k;
        }
        clearSuggestions();
    }

    void applySpacing(Preferences prefs) {
        leftSpacing = dp(prefs.size(Size.LEFT));
        rightSpacing = dp(prefs.size(Size.RIGHT));
        bottomSpacing = dp(prefs.size(Size.BOTTOM));
        requestLayout();
        invalidate();
    }

    // Resize the existing rows so changing height preserves shift, layer and predictions.
    void applyHeight(int percent) {
        heightPercent = percent;
        // A bar that covers this view is part of the screen height, but not free for keys or the editor.
        int h = getResources().getConfiguration().screenHeightDp
                - Math.round(systemBar / getResources().getDisplayMetrics().density);
        int letters = h < 400 ? 35 : h < 500 ? 40 : h < 650 ? 48 : 54;
        int digits = h < 400 ? 32 : h < 500 ? 36 : 48;
        int suggestions = h < 500 ? 38 : 50;
        float scale = Size.HEIGHT.clamp(percent) / 100f;
        // Keep space for the editor in landscape and short split-screen windows.
        float limit = h * .70f;
        maxHeight = h > 0 ? dp(limit) : Integer.MAX_VALUE;
        if (h > 0) scale = Math.min(scale, (limit - 6) / (4 * letters + digits + suggestions));
        rowHeight = dp(Math.max(MIN_ROW_DP, letters * scale));
        digitHeight = dp(Math.max(MIN_DIGIT_DP, digits * scale));
        suggestionHeight = dp(Math.max(MIN_SUGGESTION_DP, suggestions * scale));
        ((LayoutParams) bar.getLayoutParams()).weight = suggestionHeight;
        for (int i = 1; i < rowCount(); i++) {
            ((LayoutParams) getChildAt(i).getLayoutParams()).weight = layer == Layer.NUMBER ? numberHeight()
                    : i > 1 ? rowHeight : layer == Layer.CLIPBOARD ? panelHeight() : digitHeight;
        }
        requestLayout();
        invalidate();
    }

    // Four number rows, or the clipboard and a bottom row, fill the space of the five text rows.
    private int numberHeight() { return rowHeight + digitHeight / 4; }
    private int panelHeight() { return digitHeight + 3 * rowHeight; }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        // A host can keep the previous IME bounds while switching editors. Request the
        // same height on every layer. Weighted rows share the actual space, so a
        // shorter window never pushes Enter off screen.
        int rows = suggestionHeight + digitHeight + 4 * rowHeight;
        int height = resolveSize(Math.min(rows + bottomSpacing, maxHeight) + systemBar, heightSpec);

        // Limit the gaps only for this measurement. Keep 24 dp per letter where
        // possible and preserve the requested left/right balance when folding.
        int left = leftSpacing, right = rightSpacing;
        if (MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED) {
            int room = Math.max(0, MeasureSpec.getSize(widthSpec) - dp(SwissKeys.TOP.length() * 24));
            if (left + right > room) {
                left = Math.round((float) room * left / (left + right));
                right = room - left;
            }
        }
        // Give up bottom spacing before shrinking below the minimum row heights.
        int minRows = 4 * dp(MIN_ROW_DP) + dp(MIN_DIGIT_DP) + dp(MIN_SUGGESTION_DP);
        int bottom = Math.min(bottomSpacing, Math.max(0, height - systemBar - minRows));
        setPadding(left, 0, right, bottom + systemBar);
        int width = MeasureSpec.getSize(widthSpec);
        int available = width - left - right;
        split = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED && width >= dp(SPLIT_WIDTH_DP)
                && available >= dp(MIN_GAP_DP) + 2 * MAX_KEYS_PER_HALF * dp(MIN_KEY_DP);
        if (split) widthSpec = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY);
        int gap = split ? Math.max(dp(MIN_GAP_DP), available - 2 * dp(HALF_WIDTH_DP)) : 0;
        if (gap != lastSplitGap || layer != lastSplitLayer) {
            lastSplitGap = gap;
            lastSplitLayer = layer;
            pad.finish(false);
            pad.setVisibility(split && layer != null && layer != Layer.CLIPBOARD ? VISIBLE : GONE);
            for (int i = 1; i < rowCount(); i++) {
                if (getChildAt(i) instanceof LinearLayout row) splitRow(row, gap);
            }
        }
        super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // The window reports its bars only when they change, or on request.
        requestApplyInsets();
        tintSystemBar();
    }

    // Since Android 15 the keyboard's window reaches behind the system bar. Without this room, the
    // buttons that hide and switch the keyboard lie on the bottom row and take its taps. With gesture
    // navigation the bar counts as a caption bar and is twice as high as the navigation bar.
    // Older versions keep the whole view above the bar.
    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            int covered = insets.getInsets(WindowInsets.Type.systemBars()).bottom;
            if (covered != systemBar) {
                systemBar = covered;
                applyHeight(heightPercent);
            }
        }
        return super.onApplyWindowInsets(insets);
    }

    // The bar shows the keyboard's background, so its icons must stand out from that.
    private void tintSystemBar() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return;
        WindowInsetsController window = getWindowInsetsController();
        if (window == null) return;
        int darkIcons = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
        window.setSystemBarsAppearance(Color.luminance(art.background) > .5f ? darkIcons : 0, darkIcons);
    }

    int rowCount() { return getChildCount() - 1; }

    // The first key to the right of the gap.
    private int splitIndex() { return layer == Layer.NUMBER ? 3 : 5; }

    @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (pad.getVisibility() != VISIBLE) return;
        // Rounding weighted keys can shift an edge by a pixel between rows.
        // Only cover the gap shared by the split rows, never a real key or the bar.
        int l = 0, r = getWidth(), cut = splitIndex();
        for (int i = 1; i <= SPLIT_ROWS; i++) {
            LinearLayout row = (LinearLayout) getChildAt(i);
            l = Math.max(l, row.getLeft() + row.getChildAt(cut - 1).getRight());
            r = Math.min(r, row.getLeft() + row.getChildAt(cut).getLeft());
        }
        int t = getChildAt(1).getTop(), b = getChildAt(SPLIT_ROWS).getBottom();
        pad.measure(MeasureSpec.makeMeasureSpec(r - l, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(b - t, MeasureSpec.EXACTLY));
        pad.layout(l, t, r, b);
    }

    // Keep one set of keys when a fold or window resize crosses the threshold.
    // Each half gets equal width even on rows with an odd number of keys. The spacebar
    // takes a share of both halves and the gap between them, so the keys on either
    // side of it stay under the thumbs.
    private void splitRow(LinearLayout row, int gap) {
        int cut = splitIndex();
        float left = 0, right = 0;
        for (int i = 0; i < row.getChildCount(); i++) {
            Key key = (Key) row.getChildAt(i);
            if (key.space) {
                cut = i;
                left += SPACE_WEIGHT;
                right += SPACE_RIGHT_WEIGHT;
            } else if (i < cut) left += key.weight;
            else right += key.weight;
        }
        for (int i = 0; i < row.getChildCount(); i++) {
            Key key = (Key) row.getChildAt(i);
            LayoutParams params = (LayoutParams) key.getLayoutParams();
            params.leftMargin = i == cut && !key.space ? gap : 0;
            params.width = key.space ? gap : 0;
            params.weight = gap == 0 ? key.weight
                    : key.space ? SPACE_WEIGHT / left + SPACE_RIGHT_WEIGHT / right
                    : key.weight / (i < cut ? left : right);
        }
    }

    void setHapticEnabled(boolean enabled) {
        haptic = enabled;
        // Android supplies its own long-click feedback for suggestions.
        for (Key suggestion : suggestions) suggestion.setHapticFeedbackEnabled(enabled);
        clipboard.setHapticFeedbackEnabled(enabled);
    }

    void applyTheme(KeyTheme theme) {
        if (theme == art.theme) return;
        art = new KeyArt(getContext(), theme);
        setBackgroundColor(art.background);
        tintSystemBar();
        updateBar();
        pad.invalidate();
        style(this);
        invalidate();
    }

    private void style(View view) {
        if (view instanceof Key key) key.style();
        else if (view instanceof TextView note) note.setTextColor(art.ink(Face.WORD));
        else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) style(group.getChildAt(i));
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.save();
        canvas.translate(bar.getLeft(), bar.getTop());
        art.banner(canvas, bar.getWidth(), bar.getHeight(), strip);
        canvas.restore();
    }

    // Email and web addresses swap the comma with the symbol they need most.
    void start(boolean numbers, boolean predictions, int editorAction, boolean caps, String address) {
        cancelGesture();
        this.numbers = numbers;
        Layer next = home();
        // Prediction access also determines which actions Backspace advertises.
        boolean rebuild = layer != next || action != editorAction || predict != predictions
                || !comma.equals(address);
        comma = address;
        predict = predictions;
        upper = caps;
        locked = chosenShift = false;
        lastShift = 0;
        lastSpace = 0;
        clearSuggestions();
        action = editorAction;
        actionLabel = null;
        if (rebuild) show(next);
        else updateCase();
    }

    void start(boolean numbers, boolean predictions, int editorAction, boolean caps) {
        start(numbers, predictions, editorAction, caps, ",");
    }

    // Reused keys must release their old gesture before the next field can receive input.
    void cancelGesture() {
        pad.finish(false);
        if (held == null) return;
        held.cancelGesture();
        held = null;
        heldX = heldY = 0;
    }

    // The keys a field opens with, and returns to from the symbols and the clipboard.
    private Layer home() { return numbers ? Layer.NUMBER : Layer.ABC; }

    boolean started() { return layer != null; }
    boolean split() { return split; }
    void setLineNavigation(boolean enabled) {
        if (pad.lines == enabled) return;
        pad.lines = enabled;
        pad.invalidate();
    }
    boolean wantsSuggestions() { return predict && layer == Layer.ABC; }
    boolean uppercase() { return upper; }

    // A same-field restart can change a custom action label without changing the
    // field identity. Keep the rows and their state, but rebind the action itself.
    void updateAction(int editorAction, CharSequence label) {
        action = editorAction;
        actionLabel = label == null || label.length() == 0 ? null : label.toString();
        if (enterKey == null) return;
        int icon = R.drawable.enter, desc = R.string.enter;
        if (actionLabel == null) {
            switch (action) {
                case EditorInfo.IME_ACTION_NEXT -> { icon = R.drawable.next; desc = R.string.next; }
                case EditorInfo.IME_ACTION_PREVIOUS -> { icon = R.drawable.previous; desc = R.string.previous; }
                case EditorInfo.IME_ACTION_SEARCH -> { icon = R.drawable.search; desc = R.string.search; }
                case EditorInfo.IME_ACTION_SEND -> { icon = R.drawable.send; desc = R.string.send; }
                case EditorInfo.IME_ACTION_DONE -> { icon = R.drawable.done; desc = R.string.done; }
                case EditorInfo.IME_ACTION_GO -> { icon = R.drawable.go; desc = R.string.go; }
            }
        }
        enterKey.setText(actionLabel == null ? "" : actionLabel);
        enterKey.setMaxLines(actionLabel == null ? 1 : 2);
        enterKey.setEllipsize(actionLabel == null ? TextUtils.TruncateAt.MIDDLE : TextUtils.TruncateAt.END);
        enterKey.setContentDescription(actionLabel == null ? getContext().getString(desc) : actionLabel);
        if (actionLabel == null) enterKey.icon(icon);
        else enterKey.icon = null;
        enterKey.invalidate();
    }

    // Project the non-letter onto adjacent letter rows using the very same key
    // weights as the layout. This works for accessibility clicks with no coordinates.
    List<SwissKeys.Neighbour> nearbyLetters(char hit, List<SwissKeys.Neighbour> edges) {
        var result = new ArrayList<SwissKeys.Neighbour>();
        for (var edge : edges) result.add(new SwissKeys.Neighbour(edge.letter(), edge.penalty() - 36));
        if (!wantsSuggestions()) return result;
        int source = Character.isDigit(hit) ? 1 : hit == '\'' ? 4 : 5;
        LinearLayout row = (LinearLayout) getChildAt(source);
        float centre = -1, sum = 0;
        for (int i = 0; i < row.getChildCount(); ++i) {
            Key k = (Key) row.getChildAt(i);
            if (k.getVisibility() == GONE) continue;
            float weight = ((LayoutParams) k.getLayoutParams()).weight;
            if (k.value.equals(String.valueOf(hit))) centre = sum + weight / 2;
            sum += weight;
        }
        if (centre < 0) return result;
        float x = centre / sum;
        for (int r = Math.max(2, source - 1); r <= Math.min(4, source + 1); ++r) {
            LinearLayout target = (LinearLayout) getChildAt(r);
            float total = 0;
            for (int i = 0; i < target.getChildCount(); ++i) {
                total += ((LayoutParams) target.getChildAt(i).getLayoutParams()).weight;
            }
            float start = 0;
            for (int i = 0; i < target.getChildCount(); ++i) {
                Key k = (Key) target.getChildAt(i);
                float width = ((LayoutParams) k.getLayoutParams()).weight / total;
                float mid = start + width / 2;
                start += width;
                if (!letters.contains(k) || split && (x < .5f) != (mid < .5f)) continue;
                float distance = Math.abs(x - mid) / width;
                if (distance <= 1.05f) result.add(new SwissKeys.Neighbour(k.value.charAt(0), Math.round(distance * 12)));
            }
        }
        return result;
    }

    void clearSuggestions() { suggest(new String[]{"", "", ""}); }

    // Tell touch-exploration users which keys replaced the ones they knew.
    private void show(Layer next, int announcement) {
        show(next);
        announceForAccessibility(getContext().getString(announcement));
    }

    void suggest(String[] words) {
        for (int i = 0; i < suggestions.length; i++) {
            Key key = suggestions[i];
            if (key.isPressed() && !words[i].contentEquals(key.getText())) {
                key.removeCallbacks(key.save);
                key.consumed = true;
                key.setPressed(false);
            }
            key.setText(words[i]);
            // Tell TalkBack this is a suggestion, not just bare text.
            key.setContentDescription(words[i].isEmpty() ? null
                    : getContext().getString(R.string.suggestion) + ": " + words[i]);
        }
        updateBar();
    }

    /** Cut and Copy follow the selection. */
    void setSelection(boolean selection) {
        if (selected == selection) return;
        selected = selection;
        updateBar();
    }

    /** Whether the field takes editing commands, and whether there is something to paste. */
    void setEditing(boolean commands, boolean paste) {
        editable = commands;
        pasteable = paste;
        updateBar();
    }

    // The strip belongs to the words. Editing actions fill it where there are none to offer:
    // in fields without suggestions, on the other layers and over a longer selection.
    private boolean editing() {
        if (!wantsSuggestions()) return true;
        for (Key key : suggestions) if (key.getText().length() > 0) return false;
        return selected;
    }

    private void updateBar() {
        boolean editing = editing();
        for (Key key : suggestions) {
            key.setVisibility(editing ? GONE : key.getText().length() == 0 ? INVISIBLE : VISIBLE);
        }
        for (Edit edit : Edit.values()) {
            Key key = edits[edit.ordinal()];
            key.setVisibility(editing ? VISIBLE : GONE);
            key.setEnabled(switch (edit) {
                case CUT, COPY -> editable && selected;
                case PASTE -> pasteable;
                default -> editable;
            });
        }
        bar.setPadding(0, 0, editing || art.theme == KeyTheme.CLASSIC ? 0 : dp(KeyArt.STICKER), 0);
        // This runs on every keystroke. Redraw only what changed.
        KeyArt.Strip shown = editing ? KeyArt.Strip.ACTIONS : KeyArt.Strip.WORDS;
        if (strip != shown) {
            strip = shown;
            invalidate();
        }
        boolean open = layer == Layer.CLIPBOARD;
        Face face = open ? Face.CONTROL : Face.WORD;
        if (clipboard.face != face) {
            clipboard.face = face;
            clipboard.setContentDescription(getContext().getString(open ? R.string.close_clipboard : R.string.clipboard));
            clipboard.style();
        }
    }

    private void closeClipboard() {
        show(home(), numbers ? R.string.symbols : R.string.letters);
        listener.requestPredictions();
    }

    /** Shows a new copy, or removes one that expired, while the list is open. */
    void refreshClips() {
        if (layer != Layer.CLIPBOARD) return;
        // A card can move under the finger. Never paste a clip that was not touched.
        cancelGesture();
        panel.fill();
    }

    /** Shows what the Copywraith server sent, if that changes the list. */
    void clipsArrived() {
        if (layer != Layer.CLIPBOARD || panel.current()) return;
        refreshClips();
        // The cards moved without a tap. The next one may have been meant for the old order.
        panel.settled = SystemClock.uptimeMillis() + SETTLE;
    }

    private void show(Layer next) {
        pad.finish(false);
        pad.setVisibility(GONE);
        layer = next;
        lastSpace = 0;
        lastSplitGap = -1;
        lastSplitLayer = null;
        letters.clear();
        shiftKey = null;
        enterKey = null;
        spaceKey = null;
        panel = null;
        removeViews(1, rowCount() - 1);
        updateBar();
        clips.watch(layer == Layer.CLIPBOARD);
        if (layer == Layer.NUMBER) {
            for (String values : new String[]{"123+*", "456-#", "789,/"}) chars(row(numberHeight()), values);
            LinearLayout bottom = row(numberHeight());
            chars(bottom, 2 / 3f, ".0:");
            globe(bottom, 2 / 3f);
            erase(bottom, 1);
            enter(bottom, 1);
            return;
        }
        if (layer == Layer.CLIPBOARD) {
            panel = new ClipPanel();
            addView(panel, rowCount(), new LayoutParams(-1, 0, panelHeight()));
            panel.fill();
            LinearLayout bottom = row(rowHeight);
            key(bottom, numbers ? "123" : "ABC", 1.6f, Face.CONTROL, 15)
                    .command(numbers ? R.string.symbols : R.string.letters, this::closeClipboard);
            globe(bottom, 1.2f);
            spacebar(bottom);
            erase(bottom, 2);
            enter(bottom, 1.8f);
            return;
        }
        boolean abc = layer == Layer.ABC;
        boolean more = layer == Layer.MORE;
        // The same digit row on all text layers keeps the letter and symbol keys aligned.
        LinearLayout digits = row(digitHeight);
        for (char digit : "1234567890".toCharArray()) {
            Key key = key(digits, String.valueOf(digit), 1, Face.DIGIT, 18);
            key.setOnClickListener(v -> type(key.value, key.nearby));
        }
        chars(row(rowHeight), abc ? SwissKeys.TOP : more ? "~`|•√π÷×=∆" : "éèàâêîôûçß");
        chars(row(rowHeight), abc ? SwissKeys.HOME : more ? "£¥¢°^{}\\©®" : "@#%&-+()!?".replace(comma, ","));
        LinearLayout third = row(rowHeight);
        if (abc) {
            shiftKey = key(third, "", SwissKeys.SIDE, Face.CONTROL, 16);
            shiftKey.shift = true;
            shiftKey.setOnClickListener(v -> shift());
            shiftKey.action(R.id.caps_lock, R.string.caps, () -> setCapsLock(!locked));
        } else {
            key(third, more ? "123" : "=<", 1.6f, Face.CONTROL, 16)
                    .command(more ? R.string.symbols : R.string.more,
                            () -> show(more ? Layer.SYMBOLS : Layer.MORE, more ? R.string.symbols : R.string.more));
        }
        chars(third, abc ? SwissKeys.BOTTOM : more ? "[]<>«»§" : "*/:;$€\"".replace(comma, ","));
        erase(third, SwissKeys.SIDE);
        LinearLayout bottom = row(rowHeight);
        key(bottom, abc ? "?123" : "ABC", 1.6f, Face.CONTROL, 15)
                .command(abc ? R.string.symbols : R.string.letters, () -> {
                    show(abc ? Layer.SYMBOLS : Layer.ABC, abc ? R.string.symbols : R.string.letters);
                    listener.requestPredictions();
                });
        globe(bottom, 1.2f);
        // The symbols page carries the comma (or the address key) and both pages a full
        // stop, so a clause mark never needs a trip back to the letters. The underscore
        // moves to the second page.
        chars(bottom, more ? "_" : comma);
        spacebar(bottom);
        chars(bottom, ".");
        enter(bottom, 1.8f);
        updateCase();
    }

    private void globe(LinearLayout row, float weight) {
        Key globe = key(row, "", weight, Face.CONTROL, 16);
        globe.icon(R.drawable.world);
        globe.command(R.string.choose, listener::switchKeyboard);
    }

    private void spacebar(LinearLayout bottom) {
        Key space = key(bottom, "Soorsi", SPACE_WEIGHT, Face.SPACE, 15);
        space.space = true;
        space.command(R.string.space, () -> {
            if (layer == Layer.ABC && predict) {
                long now = SystemClock.uptimeMillis();
                if (lastSpace != 0 && now - lastSpace < 400) {
                    lastSpace = 0;
                    listener.doubleSpace();
                    return;
                }
                lastSpace = now;
            }
            type(" ");
        });
        space.action(R.id.cursor_left, R.string.cursor_left, () -> stepCursor(-1));
        space.action(R.id.cursor_right, R.string.cursor_right, () -> stepCursor(1));
        spaceKey = space;
        label(notice);
    }

    /**
     * Says something on the spacebar for a moment. That covers no key and no suggestion, so you
     * can type on. A toast lies over the lower letters, and from Android 13 the system drops the
     * toasts of a keyboard while another app is in front.
     */
    void notice(String text) {
        removeCallbacks(endNotice);
        label(text);
        announceForAccessibility(text);
        int time = NOTICE_MS;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Android lets people ask for more time to read messages.
            time = getContext().getSystemService(AccessibilityManager.class)
                    .getRecommendedTimeoutMillis(time, AccessibilityManager.FLAG_CONTENT_TEXT);
        }
        postDelayed(endNotice, time);
    }

    void clearNotice() {
        removeCallbacks(endNotice);
        label(null);
    }

    // The message outlives a change of layer, which builds a new spacebar.
    private void label(String message) {
        notice = message;
        if (spaceKey == null) return;
        spaceKey.setText(message == null ? spaceKey.value : message);
        spaceKey.setEllipsize(message == null ? null : TextUtils.TruncateAt.MIDDLE);
        spaceKey.style();
    }

    private void stepCursor(int direction) {
        listener.moveCursor(direction);
        listener.cursorSettled();
    }

    private void enter(LinearLayout row, float weight) {
        enterKey = key(row, "", weight, Face.ACTION, 16);
        enterKey.command(R.string.enter, listener::enter);
        updateAction(action, actionLabel);
    }

    private void erase(LinearLayout row, float weight) {
        Key k = key(row, "", weight, Face.CONTROL, 16);
        k.icon(R.drawable.erase);
        k.erase = true;
        k.command(R.string.backspace, listener::backspace);
        // Word deletion reads the text before the cursor, so it stays out of restricted fields.
        if (predict) k.action(R.id.delete_word, R.string.delete_word, listener::deleteWord);
    }

    private void chars(LinearLayout row, String values) {
        chars(row, 1, values);
    }

    private void chars(LinearLayout row, float weight, String values) {
        for (char c : values.toCharArray()) {
            Face face = layer == Layer.NUMBER && !Character.isDigit(c) ? Face.CONTROL : Face.LETTER;
            Key k = key(row, String.valueOf(c), weight, face, 22);
            if (layer == Layer.ABC && Character.isLetter(c)) letters.add(k);
            k.setOnClickListener(v -> type(k.getText().toString(), k.nearby));
        }
    }

    private void shift() {
        chosenShift = true;
        long now = SystemClock.uptimeMillis();
        if (lastShift != 0 && now - lastShift < 400) {
            setCapsLock(true);
            return;
        }
        upper = !upper;
        locked = false;
        lastShift = now;
        updateCase();
        listener.requestPredictions();
    }

    // Caps lock engages through a double tap or a long press on shift, with a distinct haptic.
    private void setCapsLock(boolean enabled) {
        locked = upper = enabled;
        chosenShift = true;
        lastShift = 0;
        updateCase();
        listener.requestPredictions();
        if (haptic) shiftKey.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    // Press Shift and slide to a letter for one capital. Shift turns on as the finger
    // reaches the letter, and type() lets go of it after that letter.
    private void armShift() {
        if (upper) return;
        slideChosen = chosenShift;
        slideLast = lastShift;
        slideShift = true;
        upper = chosenShift = true;
        lastShift = 0;
        updateCase();
        listener.requestPredictions();
    }

    // The gesture that began on Shift has ended. One that typed its letter, or that comes
    // back to Shift and lifts there, keeps the Shift it has now. Any other end, such as a
    // cancelled touch or a finger that left the row, puts Shift back where it was, so the
    // next letter is small and the cursor can drive Shift again.
    private void endSlideShift(boolean kept) {
        if (!slideShift) return;
        slideShift = false;
        if (kept) return;
        upper = false;
        chosenShift = slideChosen;
        lastShift = slideLast;
        updateCase();
        listener.requestPredictions();
    }

    // Selection updates can arrive late, so they never override a tap on Shift.
    void followCursor(boolean capitalize) {
        if (!chosenShift) autoShift(capitalize);
    }

    void autoShift(boolean enabled) {
        lastShift = 0;
        chosenShift = false;
        if (!locked && upper != enabled) {
            upper = enabled;
            updateCase();
        }
    }

    private void updateCase() {
        pad.invalidate();
        if (shiftKey == null) return;
        shiftKey.face = upper ? Face.ACTION : Face.CONTROL;
        shiftKey.icon(locked ? R.drawable.caps : R.drawable.shift);
        shiftKey.setContentDescription(getContext().getString(locked ? R.string.caps : R.string.shift));
        // Read as "Shift, on" or "Shift, off" instead of the same label in every state.
        shiftKey.checkable = true;
        shiftKey.checked = upper;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            shiftKey.setStateDescription(getContext().getString(upper ? R.string.state_on : R.string.state_off));
        }
        for (Key key : letters) key.setText(upper ? key.value.toUpperCase(Locale.ROOT) : key.value);
    }

    private void type(String text) { type(text, Collections.emptyList()); }

    private void type(String text, List<SwissKeys.Neighbour> nearby) {
        if (layer == Layer.ABC) autoShift(false);
        if (!text.equals(" ")) lastSpace = 0;
        if (text.equals(" ") && layer != home()) show(home(), numbers ? R.string.symbols : R.string.letters);
        listener.type(text, nearby);
    }

    private LinearLayout row(int weight) {
        LinearLayout row = new LinearLayout(getContext());
        addView(row, rowCount(), new LayoutParams(-1, 0, weight));
        return row;
    }

    private Key key(LinearLayout row, String value, float weight, Face face, int size) {
        Key k = new Key(value, face, size, weight);
        row.addView(k, new LayoutParams(0, -1, weight));
        return k;
    }

    private int dp(float n) { return Math.round(getResources().getDisplayMetrics().density * n); }

    // Copied text takes the place of the character rows. The strip above it keeps the actions.
    private final class ClipPanel extends ScrollView {
        private final TextView note = new TextView(getContext());
        private final ClipGrid grid = new ClipGrid();
        private final View enable, clear;
        // What the list shows at the moment.
        private List<Clips.Clip> items = List.of();
        private String message = "";
        private long settled;

        ClipPanel() {
            super(Keyboard.this.getContext());
            LinearLayout body = new LinearLayout(getContext());
            body.setOrientation(VERTICAL);
            addView(body);
            note.setTextSize(15);
            note.setTextColor(art.ink(Face.WORD));
            note.setPadding(dp(12), dp(8), dp(12), dp(8));
            body.addView(note);
            enable = button(body, R.string.turn_on, Face.CONTROL, clips::enable);
            body.addView(grid);
            clear = button(body, R.string.clear_clips, Face.WORD, clips::clear);
        }

        private View button(LinearLayout body, int label, Face face, Runnable action) {
            LinearLayout row = new LinearLayout(getContext());
            body.addView(row, new LayoutParams(-1, dp(48)));
            Key key = key(row, "", 1, face, 15);
            key.setText(label);
            key.setOnClickListener(v -> action.run());
            return row;
        }

        private String message(List<Clips.Clip> items) {
            if (clips.locked()) return getContext().getString(R.string.clips_locked);
            if (!clips.enabled()) return getContext().getString(R.string.clips_off);
            int trouble = !clips.connected() ? 0 : switch (clips.status()) {
                case OK -> 0;
                case UNREACHABLE -> R.string.copywraith_unreachable;
                case DENIED -> R.string.copywraith_denied;
                default -> R.string.copywraith_trouble;
            };
            int own = clips.unlisted() ? R.string.clip_unlisted : !items.isEmpty() || trouble != 0 ? 0
                    : clips.waiting() ? R.string.copywraith_loading
                    : clips.connected() ? R.string.clips_empty_everywhere : R.string.clips_empty;
            String text = own == 0 ? "" : getContext().getString(own);
            if (trouble == 0) return text;
            return (text.isEmpty() ? "" : text + "\n\n") + getContext().getString(trouble);
        }

        /** Whether the list already shows everything there is. */
        boolean current() {
            List<Clips.Clip> latest = clips.items();
            return latest.equals(items) && message(latest).equals(message);
        }

        // A tap this soon after the cards moved could hit the wrong one.
        private Runnable once(Runnable action) {
            return () -> { if (SystemClock.uptimeMillis() >= settled) action.run(); };
        }

        void fill() {
            items = clips.items();
            message = message(items);
            boolean locked = clips.locked(), off = !clips.enabled();
            note.setText(message);
            note.setVisibility(message.isEmpty() ? GONE : VISIBLE);
            enable.setVisibility(off && !locked ? VISIBLE : GONE);
            // Keep the cards in place, so that TalkBack stays on the button it just pressed.
            for (int i = grid.getChildCount(); i > items.size(); i--) grid.removeViewAt(i - 1);
            for (int i = grid.getChildCount(); i < items.size(); i++) grid.addView(new Card());
            boolean recent = false;
            for (int i = 0; i < items.size(); i++) {
                ((Card) grid.getChildAt(i)).show(items.get(i));
                recent |= !items.get(i).pinned();
            }
            // It would have to empty the server as well, for every device. The × removes single copies.
            clear.setVisibility(recent && !clips.connected() ? VISIBLE : GONE);
        }
    }

    // One column of cards, or two on a split keyboard. Neighbours share the taller one's height.
    private final class ClipGrid extends ViewGroup {
        ClipGrid() { super(Keyboard.this.getContext()); }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int columns = split ? 2 : 1, width = MeasureSpec.getSize(widthSpec), total = 0;
            int cell = MeasureSpec.makeMeasureSpec(width / columns, MeasureSpec.EXACTLY);
            for (int i = 0; i < getChildCount(); i += columns) {
                int height = 0, end = Math.min(getChildCount(), i + columns);
                for (int j = i; j < end; j++) {
                    getChildAt(j).measure(cell, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    height = Math.max(height, getChildAt(j).getMeasuredHeight());
                }
                for (int j = i; j < end; j++) {
                    getChildAt(j).measure(cell, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
                }
                total += height;
            }
            setMeasuredDimension(width, total);
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int columns = split ? 2 : 1, y = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View card = getChildAt(i);
                int x = i % columns * card.getMeasuredWidth();
                card.layout(x, y, x + card.getMeasuredWidth(), y + card.getMeasuredHeight());
                if (i % columns == columns - 1) y += card.getMeasuredHeight();
            }
        }
    }

    private final class Card extends LinearLayout {
        private final Key text, pin, remove;

        Card() {
            super(Keyboard.this.getContext());
            setBaselineAligned(false);
            text = key(this, "", 1, Face.CLIP, 15);
            text.getLayoutParams().height = -2;
            // Four cards and a bit of the fifth fit on a phone, which shows that the list goes on.
            text.setMinHeight(dp(48));
            pin = key(this, "", 0, Face.WORD, 16);
            remove = key(this, "", 0, Face.WORD, 16);
            remove.icon(R.drawable.close);
            pin.getLayoutParams().width = remove.getLayoutParams().width = dp(48);
            text.action(AccessibilityNodeInfo.ACTION_CLICK, R.string.paste, text::performClick);
        }

        void show(Clips.Clip clip) {
            text.setText(clip.preview(200));
            text.setOnClickListener(click(() -> {
                closeClipboard();
                listener.paste(clip.text());
            }));
            String name = clip.preview(40);
            pin.icon(clip.pinned() ? R.drawable.pinned : R.drawable.pin);
            pin.setContentDescription(getContext().getString(clip.pinned() ? R.string.unpin : R.string.pin, name));
            pin.setOnClickListener(click(() -> {
                if (clip.pinned()) clips.unpin(clip.text());
                else clips.pin(clip.text());
            }));
            // Unpin first. That keeps one stray tap from deleting text someone chose to save.
            remove.setVisibility(clip.kept() ? INVISIBLE : VISIBLE);
            remove.setContentDescription(getContext().getString(R.string.remove, name));
            remove.setOnClickListener(click(() -> clips.remove(clip.text())));
        }

        private OnClickListener click(Runnable action) {
            Runnable once = panel.once(action);
            return v -> once.run();
        }
    }

    private final class SplitPad extends View {
        private int pointer = -1;
        private float cursorX, cursorY;
        private Key pending;
        private boolean moving, selecting, lines, sentArrow;
        private final Runnable select = () -> {
            if (pointer == -1 || moving) return;
            pending = null;
            selecting = true;
            if (haptic) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            invalidate();
        };

        SplitPad(Context context) {
            super(context);
            setContentDescription(context.getString(R.string.trackpad));
            setFocusable(true);
        }

        // The faint key beside H is G, sized like H. Reserve an inert centre even
        // at the minimum gap. Never mirror a control or an editor action.
        private int strip(Key near) {
            return Math.min(Math.min(near.getWidth(), dp(48)), (getWidth() - dp(12)) / 2);
        }

        private Key target(float x, float y) {
            int cut = splitIndex();
            for (int i = 1; i <= SPLIT_ROWS; i++) {
                LinearLayout row = (LinearLayout) getChildAt(i);
                if (y + getTop() < row.getTop() || y + getTop() >= row.getBottom()) continue;
                Key a = (Key) row.getChildAt(cut - 1), b = (Key) row.getChildAt(cut);
                if (!a.typesCharacter() || !b.typesCharacter()) return null;
                if (x < strip(a)) return b;
                if (getWidth() - x <= strip(b)) return a;
                return null;
            }
            return null;
        }

        @Override protected void onDraw(Canvas canvas) {
            int w = getWidth(), cut = splitIndex();
            // A narrow gap has no room for the arrows beside the copies. They only type
            // before a drag starts, so they make way for the cursor once it does.
            boolean narrow = w < dp(152), echoes = !narrow || !moving && !selecting;
            for (int i = 1; echoes && i <= SPLIT_ROWS; i++) {
                LinearLayout row = (LinearLayout) getChildAt(i);
                Key a = (Key) row.getChildAt(cut - 1), b = (Key) row.getChildAt(cut);
                if (!a.typesCharacter() || !b.typesCharacter()) continue;
                int y = row.getTop() - getTop();
                art.echo(canvas, 0, y, strip(a), row.getHeight(), b.getText(), pending == b);
                art.echo(canvas, w - strip(b), y, strip(b), row.getHeight(), a.getText(), pending == a);
            }
            art.trackpad(canvas, w, getHeight(), !narrow, !narrow || !echoes, moving, selecting, lines);
            if (isFocused()) {
                focusRing.setColor(art.ink(Face.WORD));
                canvas.drawRoundRect(dp(1), dp(1), w - dp(1), getHeight() - dp(1),
                        dp(6), dp(6), focusRing);
            }
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            action(info, R.id.cursor_left, R.string.cursor_left);
            action(info, R.id.cursor_right, R.string.cursor_right);
            action(info, R.id.select_left, R.string.select_left);
            action(info, R.id.select_right, R.string.select_right);
            if (lines) {
                action(info, R.id.cursor_up, R.string.cursor_up);
                action(info, R.id.cursor_down, R.string.cursor_down);
                action(info, R.id.select_up, R.string.select_up);
                action(info, R.id.select_down, R.string.select_down);
            }
        }

        private void action(AccessibilityNodeInfo info, int id, int label) {
            info.addAction(new AccessibilityNodeInfo.AccessibilityAction(id, getContext().getString(label)));
        }

        @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
            int code;
            if (action == R.id.cursor_left || action == R.id.select_left) code = KeyEvent.KEYCODE_DPAD_LEFT;
            else if (action == R.id.cursor_right || action == R.id.select_right) code = KeyEvent.KEYCODE_DPAD_RIGHT;
            else if (lines && (action == R.id.cursor_up || action == R.id.select_up)) code = KeyEvent.KEYCODE_DPAD_UP;
            else if (lines && (action == R.id.cursor_down || action == R.id.select_down)) code = KeyEvent.KEYCODE_DPAD_DOWN;
            else return super.performAccessibilityAction(action, arguments);
            if (getVisibility() != VISIBLE) return false;
            listener.arrow(code, action == R.id.select_left || action == R.id.select_right
                    || action == R.id.select_up || action == R.id.select_down);
            listener.cursorSettled();
            return true;
        }

        @android.annotation.SuppressLint("ClickableViewAccessibility") // Taps click the original key.
        @Override public boolean onTouchEvent(MotionEvent event) {
            int index = event.getActionIndex();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    finish(event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN);
                    if (held != null) {
                        held.rollOver();
                        held = null;
                    }
                    pointer = event.getPointerId(index);
                    cursorX = event.getX(index);
                    cursorY = event.getY(index);
                    pending = target(cursorX, cursorY);
                    postDelayed(select, ViewConfiguration.getLongPressTimeout());
                    invalidate();
                }
                case MotionEvent.ACTION_MOVE -> {
                    if (pointer == -1) return true;
                    int i = event.findPointerIndex(pointer);
                    if (i >= 0) drag(event.getX(i), event.getY(i));
                }
                case MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                    if (event.getPointerId(index) == pointer) {
                        boolean cancelled = Build.VERSION.SDK_INT >= 33
                                && (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0;
                        if (!cancelled) drag(event.getX(index), event.getY(index));
                        finish(!cancelled);
                    }
                }
                case MotionEvent.ACTION_CANCEL -> finish(false);
            }
            return true;
        }

        private void drag(float x, float y) {
            int step = dp(CURSOR_STEP_DP), line = dp(32);
            float dx = x - cursorX, dy = y - cursorY;
            if (!moving) {
                int threshold = Math.max(step, ViewConfiguration.get(getContext()).getScaledTouchSlop());
                if (Math.max(Math.abs(dx), Math.abs(dy)) < threshold) return;
                removeCallbacks(select);
                pending = null;
                moving = true;
                invalidate();
            }
            // Each step drops drift on the other axis. A thumb can turn a corner
            // without an accumulated sideways error after moving several lines.
            boolean vertical = lines && Math.abs(dy) > Math.abs(dx) * 1.5f;
            if (vertical && Math.abs(dy) < line) return;
            if (!vertical && Math.abs(dx) < step) return;
            boolean forward = (vertical ? dy : dx) > 0;
            int code = vertical ? (forward ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP)
                    : (forward ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT);
            int count = (int) (vertical ? Math.abs(dy)/line : Math.abs(dx)/step);
            cursorX = vertical ? x : cursorX + count * (forward ? step : -step);
            cursorY = vertical ? cursorY + count * (forward ? line : -line) : y;
            sentArrow = true;
            for (int i = 0; i < count && pointer != -1; ++i) {
                listener.arrow(code, selecting);
                if (haptic) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
        }

        void finish(boolean tap) {
            if (pointer == -1) return;
            removeCallbacks(select);
            Key key = pending;
            boolean settle = sentArrow;
            pointer = -1;
            pending = null;
            moving = selecting = sentArrow = false;
            invalidate();
            if (settle) listener.cursorSettled();
            if (tap && key != null) key.performClick();
        }

        @Override protected void onDetachedFromWindow() {
            finish(false);
            super.onDetachedFromWindow();
        }
    }

    // Draw the gap inside the hit area so that touches between keycaps still type.
    // InputMethodService supplies a platform IME theme without AppCompat attributes.
    @android.annotation.SuppressLint("AppCompatCustomView")
    private final class Key extends TextView {
        final String value;
        final float weight;
        Face face;
        private Drawable icon;
        private boolean space, erase, shift, consumed, armed, dragging, touchClick;
        private int repeatDelay, pointer = -1;
        private float cursorX, dragFrom;
        private List<SwissKeys.Neighbour> nearby = Collections.emptyList();
        // The key that received the gesture keeps the stream and forwards it here while
        // slide-to-select moves the finger across the row.
        private Key delegate;
        private List<Access> access;
        private record Access(int id, CharSequence label, Runnable run) {}
        private boolean checkable, checked;
        private final int min, max;
        private int fitted;
        private final Runnable repeat = new Runnable() {
            @Override public void run() {
                armed = false;
                if (!isPressed() || !isAttachedToWindow()) return;
                consumed = true;
                listener.backspace(true);
                if (haptic) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                // After the initial delay, repeat from 64ms and accelerate towards 28ms.
                repeatDelay = repeatDelay > 70 ? 64 : Math.max(28, repeatDelay - 6);
                postDelayed(this, repeatDelay);
                armed = true;
            }
        };

        private final Runnable capsLock = new Runnable() {
            @Override public void run() {
                if (!isPressed()) return;
                consumed = true;
                setCapsLock(true);
            }
        };

        // Holding a suggestion keeps the word instead of completing it.
        private final Runnable save = new Runnable() {
            @Override public void run() {
                if (consumed || !isPressed() || !isAttachedToWindow()) return;
                performLongClick();
            }
        };

        Key(String value, Face face, int size, float weight) {
            super(Keyboard.this.getContext());
            this.value = value;
            this.weight = weight;
            this.face = face;
            setText(value);
            setTextSize(size);
            max = Math.max(dp(12), (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size,
                    getResources().getDisplayMetrics()));
            // Suggestions shrink no further than 11 sp, so a large system font stays readable
            // and long words are ellipsized instead of becoming tiny.
            min = face == Face.WORD ? sp(11) : dp(11);
            boolean clip = face == Face.CLIP;
            // A clip keeps its size and shows its start.
            if (clip) setEllipsize(TextUtils.TruncateAt.END);
            else fit(max);
            style();
            setMaxLines(clip ? 2 : 1);
            setGravity(clip ? Gravity.START | Gravity.CENTER_VERTICAL : Gravity.CENTER);
            setIncludeFontPadding(false);
            setFocusable(true);
            setClickable(true);
        }

        private int sp(float n) {
            return Math.round(getResources().getDisplayMetrics().scaledDensity * n);
        }

        private void fit(int upper) {
            if (upper == fitted) return;
            fitted = upper;
            setAutoSizeTextTypeUniformWithConfiguration(min, Math.max(min, upper), 1, TypedValue.COMPLEX_UNIT_PX);
        }

        // A single glyph cannot wrap, so the platform never shrinks it below the key width.
        // At large font scales on narrow screens m, w and W would otherwise overlap their neighbours.
        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            if (value.length() == 1 && MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
                int room = MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();
                int upper = Math.min(max, Math.round(room / .95f));
                // Leave room for descenders above the keycap shadow on compressed rows.
                int height = MeasureSpec.getSize(heightMeasureSpec);
                if (MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.UNSPECIFIED && height < dp(36)) {
                    upper = Math.min(upper, Math.round(height * .6f));
                }
                fit(upper);
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }

        void style() {
            setTextColor(art.ink(face));
            setTypeface(Typeface.DEFAULT, art.theme == KeyTheme.CLASSIC || face == Face.WORD || face == Face.CLIP
                    || art.theme == KeyTheme.SUNSET && face == Face.LETTER ? Typeface.NORMAL : Typeface.BOLD);
            int pad = dp(switch (face) {
                case CLIP -> 12;
                case WORD -> 6;
                // A message takes the room of the stickers.
                case SPACE -> notice == null ? 30 : 8;
                default -> 2;
            });
            int top = face == Face.CLIP ? dp(6) : 0;
            setPadding(pad, top, pad, face == Face.WORD && art.theme == KeyTheme.SUNSET ? dp(4) : top);
            if (icon != null) icon.setTint(art.ink(face));
            invalidate();
        }

        @Override public CharSequence getAccessibilityClassName() { return Button.class.getName(); }

        void command(int desc, Runnable callback) {
            setContentDescription(getContext().getString(desc));
            setOnClickListener(v -> callback.run());
        }

        // A named alternative for a gesture that touch exploration cannot perform.
        void action(int id, int label, Runnable callback) {
            if (access == null) access = new ArrayList<>(2);
            access.add(new Access(id, getContext().getString(label), callback));
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info);
            if (checkable && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                info.setCheckable(true);
                info.setChecked(checked);
            }
            if (access == null) return;
            for (Access extra : access) info.addAction(new AccessibilityNodeInfo.AccessibilityAction(extra.id(), extra.label()));
        }

        @Override public boolean performAccessibilityAction(int action, Bundle arguments) {
            if (access != null) for (Access extra : access) {
                if (extra.id() == action) {
                    extra.run().run();
                    return true;
                }
            }
            return super.performAccessibilityAction(action, arguments);
        }

        void icon(int id) {
            icon = getContext().getDrawable(id).mutate();
            icon.setTint(art.ink(face));
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            int index = face == Face.DIGIT ? (value.charAt(0) - '0' + 9) % 10 : 0;
            // The space bar keeps its stickers only while the label leaves room beside them.
            boolean room = !space || KeyArt.roomForStickers(getWidth(),
                    Math.round(getPaint().measureText(getText().toString())),
                    getResources().getDisplayMetrics().density);
            art.cap(canvas, getWidth(), getHeight(), face, index, isPressed(), room);
            if (icon == null) super.onDraw(canvas);
            else {
                int x = getWidth()/2, y = getHeight()/2;
                int r = Math.max(0, Math.min(dp(12), Math.min(x - dp(2), y - dp(6))));
                icon.setAlpha(isEnabled() ? 255 : 80);
                icon.setBounds(x-r, y-r, x+r, y+r);
                icon.draw(canvas);
            }
            // A focused key gets a distinct ring, not the pressed face.
            if (isFocused() && !isPressed()) {
                focusRing.setColor(art.ink(face));
                float inset = dp(1);
                canvas.drawRoundRect(inset, inset, getWidth() - inset, getHeight() - inset,
                        dp(6), dp(6), focusRing);
            }
        }

        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        // Both thumbs can reach the spacebar on a wide screen. The newer one finishes the
        // older press and takes over, just as it would on a key of its own. Returns -1 for
        // an event that belongs only to the older thumb.
        private int spaceAction(MotionEvent event) {
            int action = event.getActionMasked(), id = event.getPointerId(event.getActionIndex());
            switch (action) {
                case MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    pointer = id;
                    return MotionEvent.ACTION_DOWN;
                }
                case MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                    if (id != pointer) return -1;
                    pointer = -1;
                    return Build.VERSION.SDK_INT >= 33 && (event.getFlags() & MotionEvent.FLAG_CANCELED) != 0
                            ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP;
                }
                case MotionEvent.ACTION_CANCEL -> pointer = -1;
                default -> {
                    if (event.findPointerIndex(pointer) < 0) return -1;
                }
            }
            return action;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int action = space ? spaceAction(event) : event.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN -> {
                    pad.finish(true);
                    delegate = null;
                    if (held != null && (held != this || space)) held.rollOver();
                    held = this;
                    if (!isEnabled()) return true;
                    setPressed(true);
                    consumed = false;
                    dragging = false;
                    cursorX = dragFrom = event.getX(event.getActionIndex());
                    if (wantsSuggestions()) {
                        heldX = event.getX();
                        heldY = event.getY();
                    }
                    if (haptic) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    if (erase) {
                        repeatDelay = 380;
                        postDelayed(repeat, repeatDelay);
                        armed = true;
                    }
                    if (shift) postDelayed(capsLock, 500);
                    if (isLongClickable()) postDelayed(save, 500);
                }
                case MotionEvent.ACTION_MOVE -> {
                    if (held != this || !isEnabled()) return true;
                    if (space) {
                        float x = event.getX(event.findPointerIndex(pointer));
                        // A drag past the touch slop moves the cursor; a shorter wiggle still
                        // counts as a tap and commits a space on release.
                        if (!dragging && Math.abs(x - dragFrom)
                                > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                            // Consume the tap only once a full cursor step has been sent.
                            dragging = true;
                        }
                        int step = dp(CURSOR_STEP_DP);
                        while (dragging && Math.abs(x - cursorX) >= step) {
                            int direction = x > cursorX ? 1 : -1;
                            listener.moveCursor(direction);
                            if (haptic) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                            consumed = true;
                            cursorX += direction * step;
                        }
                    } else {
                        if (wantsSuggestions()) {
                            heldX = event.getX();
                            heldY = event.getY();
                        }
                        slideOrHold(event);
                    }
                }
                case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (held == this) {
                        held = null;
                        heldX = heldY = 0;
                    }
                    Key owner = delegate != null ? delegate : this;
                    delegate = null;
                    boolean click = owner.isPressed() && !owner.consumed
                            && action == MotionEvent.ACTION_UP;
                    owner.setPressed(false);
                    owner.removeCallbacks(owner.repeat);
                    owner.removeCallbacks(owner.capsLock);
                    owner.removeCallbacks(owner.save);
                    owner.armed = false;
                    if (dragging && consumed) listener.cursorSettled();
                    dragging = false;
                    if (click) {
                        prepareTouchClick(owner, event.getX(), event.getY());
                        owner.performClick();
                    }
                    // A repeat that put work off does it now that nothing more will follow.
                    if (erase) listener.backspaceEnded();
                    // A Shift gesture that typed its letter keeps the state type() left. One that
                    // lifts back on Shift keeps Shift on, as a tap on it does. Any other end
                    // is a cancelled slide and puts Shift back where it was.
                    if (shift) endSlideShift(click && owner != this
                            || action == MotionEvent.ACTION_UP && over(event));
                }
            }
            return true;
        }

        // Whether a touch lies on this key, with the same tolerance as slideOrHold.
        private boolean over(MotionEvent event) {
            int tolerance = dp(18);
            return event.getX() >= -tolerance && event.getX() <= getWidth() + tolerance
                    && event.getY() >= -tolerance && event.getY() <= getHeight() + tolerance;
        }

        // Keep the press only while the finger is near the key, restart the repeat when it
        // comes back, and hand the gesture to the sibling under the finger on a sideways slide.
        private void slideOrHold(MotionEvent event) {
            Key owner = delegate != null ? delegate : this;
            int tolerance = dp(18);
            float localY = event.getY() + getTop() - owner.getTop();
            if (localY < -tolerance || localY > owner.getHeight() + tolerance) {
                if (owner.isPressed()) owner.setPressed(false);
                return;
            }
            float rowX = event.getX() + getLeft();
            // Once the gesture is sliding, keep hit-testing so the finger can slide back.
            if (delegate != null || Math.abs(event.getX() - dragFrom)
                    > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
                // A press that already produced something (a repeated delete, caps lock)
                // is spent: it never types another key.
                if (!owner.consumed) {
                    LinearLayout row = (LinearLayout) getParent();
                    for (int i = 0; i < row.getChildCount(); i++) {
                        Key sibling = (Key) row.getChildAt(i);
                        if (sibling == owner || sibling.getVisibility() != VISIBLE
                                || rowX < sibling.getLeft() || rowX >= sibling.getRight()) {
                            continue;
                        }
                        // Only typing keys accept a transferred gesture, so actions and
                        // controls answer to a deliberate press alone; sliding onto one
                        // cancels instead.
                        if (sibling.typesCharacter() || sibling.space) {
                            // A press that leaves Shift for a letter gives it a capital,
                            // as a Shift chord does.
                            if (owner.shift && sibling.typesCharacter()) armShift();
                            transferTo(sibling);
                        } else if (owner.isPressed()) owner.setPressed(false);
                        return;
                    }
                }
            }
            float localX = event.getX() + getLeft() - owner.getLeft();
            boolean inside = localX >= -tolerance && localX <= owner.getWidth() + tolerance;
            if (inside && !owner.isPressed()) {
                owner.setPressed(true);
                if (owner.erase && !owner.armed) {
                    owner.repeatDelay = 64;
                    owner.postDelayed(owner.repeat, owner.repeatDelay);
                    owner.armed = true;
                }
            } else if (!inside && owner.isPressed()) {
                owner.setPressed(false);
            }
        }

        private void transferTo(Key target) {
            Key owner = delegate != null ? delegate : this;
            if (target == owner) return;
            owner.setPressed(false);
            owner.removeCallbacks(owner.repeat);
            owner.removeCallbacks(owner.capsLock);
            owner.removeCallbacks(owner.save);
            owner.armed = false;
            owner.consumed = false;
            target.setPressed(true);
            target.consumed = false;
            if (haptic) target.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            delegate = target == this ? null : target;
        }

        // Punctuation on the number pad is styled like a control but still types.
        private boolean typesCharacter() {
            return value.length() == 1 && face != Face.WORD;
        }

        // Drop a gesture that was still in flight when the field restarted, so a
        // stale pressed key cannot commit its character into the new field.
        void cancelGesture() {
            if (delegate != null) delegate.setPressed(false);
            setPressed(false);
            armed = false;
            dragging = false;
            delegate = null;
            removeCallbacks(repeat);
            removeCallbacks(capsLock);
            removeCallbacks(save);
            if (erase) listener.backspaceEnded();
            // No letter can follow this gesture any more.
            if (shift) endSlideShift(false);
        }

        // Finish a sliding or overlapping character before starting the next one.
        private void rollOver() {
            if (dragging && consumed) listener.cursorSettled();
            dragging = false;
            Key owner = delegate != null ? delegate : this;
            boolean type = owner.typesCharacter() || owner.shift || owner.space && layer == Layer.ABC;
            if (!type && !owner.erase && owner.face != Face.WORD) return;
            boolean click = type && owner.isPressed() && !owner.consumed;
            owner.removeCallbacks(owner.repeat);
            owner.removeCallbacks(owner.capsLock);
            owner.removeCallbacks(owner.save);
            owner.setPressed(false);
            owner.consumed = true;
            delegate = null;
            consumed = true;
            if (click) {
                prepareTouchClick(owner, heldX, heldY);
                owner.performClick();
            }
            // Another key takes over. The capitalisation and the strip catch up before it acts.
            if (erase) listener.backspaceEnded();
            // A Shift slide that ends here without its letter is abandoned.
            if (shift) endSlideShift(click && owner != this);
        }

        // The event belongs to the original key even after sliding. Measure the finger
        // against the laid-out letter centres, in units of each key's width and height.
        private void prepareTouchClick(Key owner, float x, float y) {
            owner.touchClick = true;
            if (!wantsSuggestions() || !owner.typesCharacter()) return;
            float rowX = getLeft() + x;
            float boardY = ((LinearLayout) getParent()).getTop() + y;
            for (Key other : letters) {
                if (other == owner || other.getWidth() == 0 || other.getHeight() == 0) continue;
                float dx = (rowX - other.getLeft()) / other.getWidth() - .5f;
                float dy = (boardY - ((LinearLayout) other.getParent()).getTop()) / other.getHeight() - .5f;
                float squared = dx * dx + dy * dy;
                // At a shared edge both centres are half a key away. Ignore distant letters.
                if (squared >= .9f * .9f) continue;
                if (owner.nearby.isEmpty()) owner.nearby = new ArrayList<>(3);
                int cost = 10 + Math.round(70 * Math.max(0, squared - .25f));
                owner.nearby.add(new SwissKeys.Neighbour(other.value.charAt(0), cost));
            }
        }

        @Override public boolean performClick() {
            if (!isEnabled()) return false;
            // The touch path has already given feedback on ACTION_DOWN.
            if (haptic && !touchClick) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            touchClick = false;
            try {
                return super.performClick();
            } finally {
                // A later accessibility click has no physical position.
                nearby = Collections.emptyList();
            }
        }

        @Override public boolean performLongClick() {
            if (isLongClickable()) consumed = true;
            return super.performLongClick();
        }

        @Override protected void onDetachedFromWindow() {
            removeCallbacks(repeat);
            removeCallbacks(capsLock);
            armed = false;
            if (held == this) {
                held = null;
                heldX = heldY = 0;
            }
            if (dragging && consumed) listener.cursorSettled();
            dragging = false;
            removeCallbacks(save);
            // The key leaves with its layer or its keyboard.
            if (erase) listener.backspaceEnded();
            // The key is leaving with the layer or the keyboard.
            if (shift) endSlideShift(false);
            super.onDetachedFromWindow();
        }
    }
}
