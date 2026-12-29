package ch.lkm.soorsi;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.LabelFormatter;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import ch.lkm.soorsi.Preferences.Size;

public final class MainActivity extends Activity {
    private ThemePicker themes;
    private ChatImport imports;
    private ServerSetup server;
    private TextView privacy;
    private AlertDialog spellingDialog;
    private Preferences prefs;
    private TextView instructions;
    private MaterialButton setup;
    private ChipGroup vocabulary;
    private TextInputEditText spelling;
    private InputMethodManager imm;
    private boolean keyboardOpen;
    private static final String STATE_SPELLING_OPEN = "spelling_open";
    private static final String STATE_SPELLING_FROM = "spelling_from";
    private static final String STATE_SPELLING_TO = "spelling_to";
    private static final String STATE_SERVER = "server_address";

    private int dp(int n) { return Math.round(getResources().getDisplayMetrics().density * n); }

    // How far the focused field reaches below the visible part of the page.
    private static int hiddenBelow(ScrollView scroll) {
        View focus = scroll.findFocus();
        if (focus == null) return 0;
        Rect field = new Rect(0, 0, focus.getWidth(), focus.getHeight());
        scroll.offsetDescendantRectToMyCoords(focus, field);
        return field.bottom - (scroll.getScrollY() + scroll.getHeight() - scroll.getPaddingBottom());
    }

    // Scroll only as far as needed to lift the focused field above the keyboard.
    private static void revealFocus(ScrollView scroll) {
        int hidden = hiddenBelow(scroll);
        if (hidden > 0) scroll.scrollBy(0, hidden);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        prefs = new Preferences(this);
        imm = getSystemService(InputMethodManager.class);
        ScrollView scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        scroll.setBackgroundColor(getColor(R.color.paper));
        ViewCompat.setOnApplyWindowInsetsListener(scroll, (v, insets) -> {
            var safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            int gutter = Math.max(dp(22), (v.getWidth() - dp(520)) / 2);
            // The keyboard only changes the padding, and a ScrollView doesn't follow that by itself.
            // While the keyboard is open, a field that the user scrolled away from stays where it is.
            // Otherwise the page would run off while a finger drags the keyboard height.
            boolean open = insets.isVisible(WindowInsetsCompat.Type.ime());
            boolean follow = open && (!keyboardOpen || hiddenBelow(scroll) <= 0);
            keyboardOpen = open;
            v.setPadding(safe.left + gutter, safe.top + dp(22), safe.right + gutter, safe.bottom + dp(32));
            if (follow) v.post(() -> revealFocus(scroll));
            return insets;
        });
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (r - l != or - ol) ViewCompat.requestApplyInsets(v);
        });
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        TextView title = label(body, 0, 38, 0);
        title.setText(getApplicationInfo().loadLabel(getPackageManager()));
        title.setLetterSpacing(-0.04f);
        title.setTypeface(android.graphics.Typeface.create(
                android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD));
        TextView slogan = label(body, R.string.slogan, 22, 0);
        slogan.setTextColor(getColor(R.color.lake));
        label(body, R.string.languages, 15, 8);

        instructions = label(body, R.string.enable_hint, 16, 24);
        setup = new MaterialButton(this);
        setup.setMinHeight(dp(56));
        body.addView(setup);
        heading(body, R.string.keyboard_theme, 16, 12);
        themes = new ThemePicker(this, prefs, body);
        TextInputEditText sample = field(body, R.string.try_here, 16);
        sample.setId(R.id.sample);
        sample.setMinLines(2);
        sample.setMaxLines(5);
        sample.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE |
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        ((TextInputLayout) sample.getTag()).setPlaceholderText(getString(R.string.example));
        boolean wide = getResources().getConfiguration().screenWidthDp >= Keyboard.SPLIT_WIDTH_DP;
        label(body, wide ? R.string.split_hint : R.string.gesture_hint, 14, 4);
        label(body, R.string.clipboard_hint, 14, 0);

        sizeControl(body, Size.HEIGHT, R.string.keyboard_height, R.id.height_slider,
                R.id.reset_height, R.string.reset_height);
        sizeControl(body, Size.LEFT, R.string.left_spacing, R.id.left_spacing_slider,
                R.id.reset_left_spacing, R.string.reset_left_spacing);
        sizeControl(body, Size.RIGHT, R.string.right_spacing, R.id.right_spacing_slider,
                R.id.reset_right_spacing, R.string.reset_right_spacing);
        sizeControl(body, Size.BOTTOM, R.string.bottom_spacing, R.id.bottom_spacing_slider,
                R.id.reset_bottom_spacing, R.string.reset_bottom_spacing);
        heading(body, R.string.typing, 20, 24);
        typingSwitch(body, R.string.auto_space, prefs.autoSpace())
                .setOnCheckedChangeListener((v, on) -> prefs.setAutoSpace(on));
        typingSwitch(body, R.string.autocorrect, prefs.correct())
                .setOnCheckedChangeListener((v, on) -> prefs.setCorrect(on));
        label(body, R.string.undo, 14, 0);
        typingSwitch(body, R.string.haptic, prefs.haptic())
                .setOnCheckedChangeListener((v, on) -> prefs.setHaptic(on));
        typingSwitch(body, R.string.clipboard_history, prefs.clipboard())
                .setOnCheckedChangeListener((v, on) -> prefs.setClipboard(on));
        label(body, R.string.clipboard_help, 14, 0);
        server = new ServerSetup(this, prefs, body, this::showPrivacy);
        typingSwitch(body, R.string.learning, prefs.learning())
                .setOnCheckedChangeListener((v, on) -> prefs.setLearning(on));
        label(body, R.string.learning_help, 14, 0);
        imports = new ChatImport(this, prefs, body);
        Object retained = getLastNonConfigurationInstance();
        if (retained instanceof ChatImport.Pending pending) imports.restore(pending);

        heading(body, R.string.vocabulary, 20, 24);
        LinearLayout row = new LinearLayout(this);
        var config = getResources().getConfiguration();
        boolean stack = config.screenWidthDp < 300 * config.fontScale;
        if (stack) row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        spelling = field(row, R.string.word_hint, 0);
        spelling.setId(R.id.spelling);
        spelling.setSingleLine();
        spelling.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        spelling.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        if (!stack) ((TextInputLayout) spelling.getTag()).setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        MaterialButton add = new MaterialButton(this);
        add.setText(R.string.add);
        add.setMinHeight(dp(56));
        add.setOnClickListener(v -> addWord());
        spelling.setOnEditorActionListener((v,action,key) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            addWord();
            return true;
        });
        LinearLayout.LayoutParams buttonSize = new LinearLayout.LayoutParams(-2, -2);
        if (stack) buttonSize.topMargin = dp(8);
        else buttonSize.setMarginStart(dp(8));
        row.addView(add, buttonSize);
        body.addView(row);
        MaterialButton prefer = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        prefer.setText(R.string.prefer);
        prefer.setMinHeight(dp(56));
        prefer.setOnClickListener(v -> preferSpelling());
        body.addView(prefer);
        vocabulary = new ChipGroup(this);
        body.addView(vocabulary);
        showWords();
        heading(body, R.string.chat_title, 20, 24);
        label(body, R.string.chat_help, 15, 2);
        imports.addPicker(body);
        privacy = label(body, 0, 14, 22);
        showPrivacy();
        setContentView(scroll);
        if (state != null && state.getBoolean(STATE_SPELLING_OPEN, false)) {
            preferSpelling(state.getString(STATE_SPELLING_FROM, ""),
                    state.getString(STATE_SPELLING_TO, ""));
        }
        if (state != null && state.containsKey(STATE_SERVER)) server.open(state.getString(STATE_SERVER, ""));
    }

    // The promise to stay offline holds until the user connects a server.
    private void showPrivacy() {
        privacy.setText(prefs.copywraith() == null ? R.string.privacy : R.string.privacy_connected);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (server.address() != null) state.putString(STATE_SERVER, server.address());
        if (spellingDialog != null && spellingDialog.isShowing()) {
            state.putBoolean(STATE_SPELLING_OPEN, true);
            View from = spellingDialog.findViewById(R.id.original);
            View to = spellingDialog.findViewById(R.id.preferred);
            if (from instanceof TextInputEditText f) state.putString(STATE_SPELLING_FROM, f.getText().toString());
            if (to instanceof TextInputEditText t) state.putString(STATE_SPELLING_TO, t.getText().toString());
        }
    }

    private MaterialSwitch typingSwitch(LinearLayout body, int label, boolean checked) {
        MaterialSwitch control = new MaterialSwitch(this);
        control.setMinHeight(dp(56));
        control.setText(label);
        control.setTextSize(16);
        control.setChecked(checked);
        body.addView(control);
        return control;
    }

    private void sizeControl(LinearLayout body, Size setting, int title, int sliderId,
                             int resetId, int resetLabel) {
        // Keep the value in the heading so the label can wrap at large font sizes.
        TextView heading = heading(body, title, 16, 8);
        int format = setting == Size.HEIGHT ? R.string.height_percent : R.string.spacing_dp;
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        Slider slider = new Slider(this);
        slider.setId(sliderId);
        slider.setContentDescription(getString(title));
        slider.setValueFrom(setting.min);
        slider.setValueTo(setting.max);
        slider.setStepSize(setting.step);
        slider.setTickVisible(setting == Size.HEIGHT);
        slider.setLabelBehavior(LabelFormatter.LABEL_GONE);
        slider.setLabelFormatter(value -> getString(format, (int) value));
        slider.setTrackActiveTintList(ColorStateList.valueOf(getColor(R.color.lake)));
        slider.setTrackInactiveTintList(ColorStateList.valueOf(getColor(R.color.slider_track)));
        LinearLayout.LayoutParams track = new LinearLayout.LayoutParams(0, -2, 1);
        track.setMarginEnd(dp(8));
        row.addView(slider, track);
        // An icon keeps its 48 dp where a text button would squeeze the track.
        MaterialButton reset = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialIconButtonStyle);
        reset.setId(resetId);
        reset.setIconResource(R.drawable.reset);
        reset.setContentDescription(getString(resetLabel));
        reset.setTooltipText(getString(resetLabel));
        reset.setOnClickListener(v -> slider.setValue(setting.defaultValue));
        row.addView(reset, new LinearLayout.LayoutParams(-2, -2));
        body.addView(row);

        int initial = prefs.size(setting);
        slider.setValue(initial);
        showSize(heading, title, getString(format, initial));
        reset.setEnabled(initial != setting.defaultValue);
        slider.addOnChangeListener((view, value, fromUser) -> {
            int chosen = (int) value;
            showSize(heading, title, getString(format, chosen));
            reset.setEnabled(chosen != setting.defaultValue);
            prefs.setSize(setting, chosen);
        });
    }

    private void showSize(TextView heading, int title, String value) {
        SpannableString text = new SpannableString(getString(title) + "  " + value);
        text.setSpan(new ForegroundColorSpan(getColor(R.color.lake)), text.length() - value.length(),
                text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        heading.setText(text);
    }

    // Lets TalkBack users jump between the sections with "by headings" navigation.
    private TextView heading(LinearLayout parent, int id, int size, int gap) {
        TextView label = label(parent, id, size, gap);
        ViewCompat.setAccessibilityHeading(label, true);
        return label;
    }

    TextView label(LinearLayout parent, int id, int size, int gap) {
        TextView label = new TextView(this);
        if (id != 0) label.setText(id);
        label.setTextSize(size);
        label.setTextColor(getColor(size < 17 ? R.color.muted : R.color.ink));
        label.setPadding(0, dp(gap), 0, dp(5));
        parent.addView(label);
        return label;
    }

    private TextInputEditText field(LinearLayout parent, int hint, int gap) {
        TextInputLayout wrap = new TextInputLayout(this, null,
                com.google.android.material.R.attr.textInputOutlinedStyle);
        wrap.setHint(hint);
        TextInputEditText editor = new TextInputEditText(wrap.getContext());
        editor.setTag(wrap);
        editor.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        wrap.addView(editor);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = dp(gap);
        parent.addView(wrap, size);
        return editor;
    }

    @Override protected void onResume() {
        super.onResume();
        updateSetup();
    }

    // Dismissing the keyboard picker can restore focus without another onResume.
    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) updateSetup();
    }

    private void updateSetup() {
        boolean enabled = false;
        String selected = Settings.Secure.getString(getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        boolean active = false;
        for (var info : imm.getEnabledInputMethodList()) {
            if (getPackageName().equals(info.getPackageName())) {
                enabled = true;
                active = info.getId().equals(selected);
            }
        }
        instructions.setVisibility(active ? View.GONE : View.VISIBLE);
        instructions.setText(enabled ? R.string.choose_hint : R.string.enable_hint);
        setup.setText(enabled ? R.string.choose : R.string.enable);
        if (enabled) setup.setOnClickListener(v -> imm.showInputMethodPicker());
        else setup.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
    }

    @Override public Object onRetainNonConfigurationInstance() {
        return imports == null ? null : imports.retain();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == ChatImport.PICK && result == RESULT_OK && data != null) {
            imports.open(data.getData());
        }
    }

    @Override protected void onDestroy() {
        if (themes != null) themes.close();
        if (imports != null) imports.close();
        if (server != null) server.close();
        if (spellingDialog != null) spellingDialog.dismiss();
        super.onDestroy();
    }

    private void addWord() {
        String word = spelling.getText().toString().trim();
        if (!valid(spelling, word)) return;
        prefs.change(word, true);
        spelling.setText("");
        showWords();
    }

    TextInputEditText privateWord(LinearLayout form, int label) {
        TextInputEditText input = field(form, label, 12);
        ((TextInputLayout) input.getTag()).setExpandedHintEnabled(false);
        input.setSingleLine();
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        return input;
    }

    private void preferSpelling() {
        preferSpelling("", "");
    }

    private void preferSpelling(String initialFrom, String initialTo) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(24), 0, dp(24), 0);
        label(form, R.string.prefer_hint, 15, 10);
        TextInputEditText from = privateWord(form, R.string.instead);
        TextInputEditText to = privateWord(form, R.string.preferred);
        from.setId(R.id.original);
        to.setId(R.id.preferred);
        from.setText(initialFrom);
        to.setText(initialTo);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(form);
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.prefer_title).setView(scroll)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save, null).show();
        spellingDialog = dialog;
        dialog.setOnDismissListener(d -> spellingDialog = null);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String original = from.getText().toString().trim();
            String preferred = to.getText().toString().trim();
            if (!valid(from, original) || !valid(to, preferred)) return;
            if (Prediction.lower(original).equals(Prediction.lower(preferred))) {
                to.setError(getString(R.string.different));
                return;
            }
            prefs.prefer(original, preferred);
            showWords();
            dialog.dismiss();
        });
    }

    private boolean valid(TextInputEditText input, String word) {
        if (word.matches("[\\p{L}][\\p{L}'’]{0,39}")) return true;
        input.setError(getString(R.string.invalid_word));
        return false;
    }

    private void showWords() {
        vocabulary.removeAllViews();
        for (String word : prefs.words()) {
            chip(word, () -> prefs.change(word, false));
        }
        prefs.preferred().forEach((from, to) ->
                chip(from + " → " + to, () -> prefs.prefer(from, null)));
    }

    private void chip(String title, Runnable remove) {
        Chip chip = new Chip(this);
        chip.setText(title);
        chip.setCloseIconVisible(true);
        chip.setCloseIconContentDescription(getString(R.string.remove, title));
        chip.setOnCloseIconClickListener(v -> {
            remove.run();
            showWords();
        });
        vocabulary.addView(chip);
    }
}
