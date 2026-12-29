package ch.lkm.soorsi;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.widget.TextViewCompat;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.radiobutton.MaterialRadioButton;

final class ThemePicker {
    private final Activity activity;
    private final Preferences prefs;
    private final Swatch current;
    private AlertDialog dialog;

    ThemePicker(Activity activity, Preferences prefs, LinearLayout parent) {
        this.activity = activity;
        this.prefs = prefs;
        current = new Swatch(prefs.theme());
        current.setCompoundDrawablesWithIntrinsicBounds(0, 0, R.drawable.expand, 0);
        current.setOnClickListener(v -> show());
        current.setContentDescription(activity.getString(R.string.current_theme, prefs.theme().title));
        parent.addView(current, new LinearLayout.LayoutParams(-1, -2));
    }

    private void show() {
        ScrollView scroll = new ScrollView(activity);
        LinearLayout choices = new LinearLayout(activity);
        choices.setOrientation(LinearLayout.VERTICAL);
        choices.setPadding(dp(8), dp(12), dp(16), 0);
        scroll.addView(choices);
        for (KeyTheme theme : KeyTheme.values()) {
            LinearLayout row = new LinearLayout(activity);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(4), 0, dp(4));
            MaterialRadioButton radio = new MaterialRadioButton(activity);
            radio.setChecked(theme == prefs.theme());
            radio.setContentDescription(theme.title);
            radio.setMinWidth(dp(40));
            row.addView(radio);
            Swatch sample = new Swatch(theme);
            sample.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            sample.setFocusable(false);
            row.addView(sample, new LinearLayout.LayoutParams(0, -2, 1));
            View.OnClickListener select = v -> {
                prefs.setTheme(theme);
                current.display(theme);
                current.setContentDescription(activity.getString(R.string.current_theme, theme.title));
                dialog.dismiss();
            };
            sample.setOnClickListener(select);
            radio.setOnClickListener(select);
            choices.addView(row);
        }
        dialog = new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.keyboard_theme).setView(scroll)
                .setNegativeButton(android.R.string.cancel, null).show();
        dialog.setOnDismissListener(d -> dialog = null);
    }

    void close() {
        if (dialog != null) dialog.dismiss();
    }

    private int dp(int n) { return Math.round(activity.getResources().getDisplayMetrics().density * n); }

    @android.annotation.SuppressLint("AppCompatCustomView")
    private final class Swatch extends TextView {
        private KeyArt art;
        private final android.graphics.Paint outline = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        Swatch(KeyTheme theme) {
            super(activity);
            setGravity(Gravity.CENTER);
            setTextSize(17);
            setTypeface(Typeface.DEFAULT_BOLD);
            setMinHeight(dp(56));
            setPadding(dp(34), dp(10), dp(34), dp(10));
            setClipToOutline(true);
            setFocusable(true);
            outline.setStyle(android.graphics.Paint.Style.STROKE);
            outline.setStrokeWidth(dp(2));
            display(theme);
        }

        void display(KeyTheme theme) {
            art = new KeyArt(activity, theme);
            setText(theme.title);
            setTextColor(art.ink(KeyArt.Face.WORD));
            TextViewCompat.setCompoundDrawableTintList(this, getTextColors());
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(12));
            bg.setColor(art.background);
            setBackground(bg);
        }

        @Override public CharSequence getAccessibilityClassName() { return Button.class.getName(); }

        // Nothing in the swatch is a stateful drawable, so a press alone wouldn't redraw it.
        @Override protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            art.banner(c, getWidth(), getHeight(), KeyArt.Strip.SAMPLE);
            super.onDraw(c);
            // An inset outline in the theme's ink color is a clear focus/press cue
            // that keeps the resting background and label contrast intact.
            if (isPressed() || isFocused()) {
                outline.setColor(art.ink(KeyArt.Face.WORD));
                float inset = dp(2), radius = dp(10);
                c.drawRoundRect(inset, inset, getWidth() - inset, getHeight() - inset,
                        radius, radius, outline);
            }
        }
    }
}
