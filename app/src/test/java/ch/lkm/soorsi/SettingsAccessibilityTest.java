package ch.lkm.soorsi;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import com.google.android.material.slider.Slider;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;

/** TalkBack navigation and spoken values in the settings app. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=31, qualifiers="w360dp-h800dp-mdpi")
public class SettingsAccessibilityTest {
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

    // Material composes the thumb's description from the label, its own "Value" word and the formatter.
    private static String spoken(android.content.Context context, int label, int percent) {
        return context.getString(label) + "," + context.getString(com.google.android.material.R.string.material_slider_value)
                + ", " + percent + "%";
    }

    private static View text(View root, String title) {
        if (root instanceof TextView v && title.contentEquals(v.getText())) return root;
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = text(group.getChildAt(i), title);
                if (match != null) return match;
            }
        }
        return null;
    }

    @Test public void sectionTitlesAreHeadingsAndHelpersAreNot() {
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            View content = activity.get().findViewById(android.R.id.content);
            for (int id : new int[]{R.string.keyboard_theme, R.string.keyboard_height, R.string.typing,
                    R.string.vocabulary, R.string.chat_title}) {
                String title = activity.get().getString(id);
                View heading = text(content, title);
                assertNotNull(title, heading);
                assertTrue(title, heading.isAccessibilityHeading());
            }
            for (int id : new int[]{R.string.undo, R.string.learning_help, R.string.chat_help, R.string.privacy,
                    R.string.auto_space, R.string.enable_hint}) {
                String helper = activity.get().getString(id);
                View label = find(content, helper);
                assertNotNull(helper, label);
                assertFalse(helper, label.isAccessibilityHeading());
            }
        }
    }

    @Test public void sliderReadsItsPercentageOnce() {
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity main = activity.get();
            Slider slider = main.findViewById(R.id.height_slider);
            slider.measure(android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(100, android.view.View.MeasureSpec.EXACTLY));
            slider.layout(0, 0, 600, 100);
            // TalkBack focuses the slider's thumb; Material speaks the label formatter there.
            AccessibilityNodeInfoCompat thumb = new AccessibilityNodeInfoCompat(
                    slider.getAccessibilityNodeProvider().createAccessibilityNodeInfo(0));
            assertEquals(spoken(main, R.string.keyboard_height, 100), thumb.getContentDescription().toString());
            assertEquals(100f, thumb.getRangeInfo().getCurrent(), 0f);
            View percent = find(main.findViewById(android.R.id.content), "100%");
            assertNotNull(percent);
            assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, percent.getImportantForAccessibility());
            slider.setValue(80);
            shadowOf(Looper.getMainLooper()).idle();
            thumb = new AccessibilityNodeInfoCompat(slider.getAccessibilityNodeProvider().createAccessibilityNodeInfo(0));
            assertEquals(spoken(main, R.string.keyboard_height, 80), thumb.getContentDescription().toString());
            assertEquals("80%", ((TextView) percent).getText().toString());
            main.findViewById(R.id.reset_height).performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(spoken(main, R.string.keyboard_height, 100), new AccessibilityNodeInfoCompat(
                    slider.getAccessibilityNodeProvider().createAccessibilityNodeInfo(0)).getContentDescription().toString());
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

    @Test public void learnedWordRowsSayHowManyMessagesUsedThem() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            Uri uri = Uri.parse("content://test.provider/example.txt");
            String chat = ("14.03.26, 17:15 - Alex: öppis Soorsisch\n14.03.26, 17:23 - Other: privat\n").repeat(3);
            shadowOf(activity.getContentResolver()).registerInputStreamSupplier(uri,
                    () -> new ByteArrayInputStream(chat.getBytes(StandardCharsets.UTF_8)));
            View content = activity.findViewById(android.R.id.content);
            find(content, activity.getString(R.string.pick_chat)).performClick();
            activity.onActivityResult(ChatImport.PICK, Activity.RESULT_OK, new Intent().setData(uri));
            AlertDialog senders = afterRead(activity);
            senders.getListView().performItemClick(null, 0, 0);
            AlertDialog review = afterRead(activity);
            ListView rows = review.getListView();
            View row = rows.getAdapter().getView(0, null, rows);
            assertEquals("soorsisch, 3 messages", row.getContentDescription());
            assertEquals("soorsisch   ·   3", ((TextView) row).getText().toString());
            review.getListView().performItemClick(null, 0, 0);
            review.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            find(content, activity.getString(R.string.review_saved, 1)).performClick();
            AlertDialog saved = (AlertDialog) ShadowDialog.getLatestDialog();
            View savedRow = saved.getListView().getAdapter().getView(0, null, saved.getListView());
            assertEquals("soorsisch", savedRow.getContentDescription().toString());
        }
    }

    @Test @Config(qualifiers = "de-rCH-w360dp-h800dp-mdpi")
    public void germanHeadingsAndRowDescriptions() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            View content = activity.findViewById(android.R.id.content);
            for (String title : new String[]{"Tippen", "Meine Wörter", "Aus WhatsApp importieren", "Tastaturhöhe", "Tastaturdesign"}) {
                View heading = text(content, title);
                assertNotNull(title, heading);
                assertTrue(title, heading.isAccessibilityHeading());
            }
            Slider slider = activity.findViewById(R.id.height_slider);
            slider.measure(android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(100, android.view.View.MeasureSpec.EXACTLY));
            slider.layout(0, 0, 600, 100);
            assertEquals(spoken(activity, R.string.keyboard_height, 100), new AccessibilityNodeInfoCompat(
                    slider.getAccessibilityNodeProvider().createAccessibilityNodeInfo(0)).getContentDescription().toString());
            ((EditText) content.findViewById(R.id.spelling)).setText("Soorsisch");
            find(content, activity.getString(R.string.add)).performClick();
            Uri uri = Uri.parse("content://test.provider/beispiel.txt");
            String chat = ("14.03.26, 17:15 - Alex: öppis Soorsisch\n14.03.26, 17:23 - Other: privat\n").repeat(3);
            shadowOf(activity.getContentResolver()).registerInputStreamSupplier(uri,
                    () -> new ByteArrayInputStream(chat.getBytes(StandardCharsets.UTF_8)));
            find(content, activity.getString(R.string.pick_chat)).performClick();
            activity.onActivityResult(ChatImport.PICK, Activity.RESULT_OK, new Intent().setData(uri));
            afterRead(activity).getListView().performItemClick(null, 0, 0);
            AlertDialog review = afterRead(activity);
            assertEquals("soorsisch, 3 Nachrichten",
                    review.getListView().getAdapter().getView(0, null, review.getListView()).getContentDescription());
        }
    }
}
