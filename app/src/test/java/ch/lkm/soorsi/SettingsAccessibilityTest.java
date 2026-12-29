package ch.lkm.soorsi;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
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
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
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

    // Matches a title exactly, or as the start of a heading that carries a value after two spaces.
    private static View text(View root, String title) {
        if (root instanceof TextView v && (title.contentEquals(v.getText())
                || v.getText().toString().startsWith(title + "  "))) return root;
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
            for (int id : new int[]{R.string.keyboard_theme, R.string.keyboard_height, R.string.left_spacing,
                    R.string.right_spacing, R.string.bottom_spacing, R.string.typing, R.string.vocabulary,
                    R.string.chat_title}) {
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

    private static String headingText(String title, int percent) {
        return title + "  " + percent + "%";
    }

    // Lines may only break between words; a word split in the middle is the defect.
    private static void assertBreaksOnlyBetweenWords(TextView heading) {
        String text = heading.getText().toString();
        android.text.Layout layout = heading.getLayout();
        assertNotNull(layout);
        for (int line = 1; line < layout.getLineCount(); line++) {
            assertTrue(text, Character.isWhitespace(text.charAt(layout.getLineStart(line) - 1)));
        }
    }

    private static void render(View view, int width, String name) throws Exception {
        view.measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED));
        view.layout(0, 0, width, view.getMeasuredHeight());
        android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(width, view.getHeight(),
                android.graphics.Bitmap.Config.ARGB_8888);
        view.draw(new android.graphics.Canvas(bitmap));
        java.io.File folder = new java.io.File("build/previews");
        folder.mkdirs();
        try (var out = new java.io.FileOutputStream(new java.io.File(folder, name + ".png"))) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private static boolean contains(View root, View target) {
        if (root == target) return true;
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                if (contains(group.getChildAt(i), target)) return true;
            }
        }
        return false;
    }

    @Test public void typingSampleComesBeforeTheSizeControls() {
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity main = activity.get();
            ViewGroup content = main.findViewById(android.R.id.content);
            ViewGroup scroll = (ViewGroup) content.getChildAt(0);
            ViewGroup body = (ViewGroup) scroll.getChildAt(0);
            View sample = main.findViewById(R.id.sample);
            View height = main.findViewById(R.id.height_slider);
            int sampleIndex = -1, heightIndex = -1;
            for (int i = 0; i < body.getChildCount(); i++) {
                if (contains(body.getChildAt(i), sample)) sampleIndex = i;
                if (contains(body.getChildAt(i), height)) heightIndex = i;
            }
            assertTrue(sampleIndex >= 0);
            assertTrue(heightIndex >= 0);
            assertTrue("The demonstration should be visible before the sliders", sampleIndex < heightIndex);
        }
    }

    // The height slider resizes the open keyboard. The page must not run away from the finger on it,
    // even if a field further down still has the focus.
    @Test public void resizingTheKeyboardLeavesThePageWhereTheUserScrolledIt() {
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity main = activity.get();
            ScrollView scroll = (ScrollView) ((ViewGroup) main.findViewById(android.R.id.content)).getChildAt(0);
            View spelling = main.findViewById(R.id.spelling);
            keyboardInset(scroll, 0);
            spelling.requestFocusFromTouch();
            keyboardInset(scroll, 330);
            int opened = scroll.getScrollY();
            assertTrue("opening the keyboard shows the field", opened > 0);
            scroll.scrollTo(0, 0);
            keyboardInset(scroll, 360);
            assertEquals(0, scroll.getScrollY());
            // A field that is still in view stays in view above the larger keyboard.
            scroll.scrollTo(0, opened);
            keyboardInset(scroll, 330);
            keyboardInset(scroll, 360);
            Rect field = new Rect(0, 0, spelling.getWidth(), spelling.getHeight());
            scroll.offsetDescendantRectToMyCoords(spelling, field);
            field.offset(0, -scroll.getScrollY());
            assertTrue("spelling " + field, field.top >= 0 && field.bottom <= 800 - 360);
            // Closing and opening the keyboard brings the field back.
            scroll.scrollTo(0, 0);
            keyboardInset(scroll, 0);
            assertEquals(0, scroll.getScrollY());
            keyboardInset(scroll, 330);
            assertTrue(scroll.getScrollY() > 0);
        }
    }

    // With the keyboard covering the lower 330 of 800 dp, the sample must end up above it.
    @Test public void openingTheKeyboardBringsTheTypingSampleIntoView() {
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity main = activity.get();
            ScrollView scroll = (ScrollView) ((ViewGroup) main.findViewById(android.R.id.content)).getChildAt(0);
            View sample = main.findViewById(R.id.sample);
            keyboardInset(scroll, 0);
            assertEquals(0, scroll.getScrollY());
            sample.requestFocusFromTouch();
            assertTrue(sample.isFocused());
            keyboardInset(scroll, 330);
            Rect field = new Rect(0, 0, sample.getWidth(), sample.getHeight());
            scroll.offsetDescendantRectToMyCoords(sample, field);
            field.offset(0, -scroll.getScrollY());
            assertTrue("sample " + field, field.top >= 0 && field.bottom <= 800 - 330);
            // A field above the visible part stays where the user scrolled it.
            scroll.scrollTo(0, scroll.getScrollY() + 300);
            int scrolled = scroll.getScrollY();
            keyboardInset(scroll, 360);
            assertEquals(scrolled, scroll.getScrollY());
        }
    }

    private static void keyboardInset(ScrollView scroll, int height) {
        int ime = WindowInsetsCompat.Type.ime();
        ViewCompat.dispatchApplyWindowInsets(scroll, new WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 24, 0, 24))
                .setInsets(ime, Insets.of(0, 0, 0, height)).setVisible(ime, height > 0).build());
        scroll.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY));
        scroll.layout(0, 0, 360, 800);
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void pressingAThemeSwatchRedrawsIt() {
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            View swatch = ReflectionHelpers.getField(
                    ReflectionHelpers.getField(activity.get(), "themes"), "current");
            shadowOf(Looper.getMainLooper()).idle();
            for (boolean pressed : new boolean[]{true, false}) {
                shadowOf(swatch).clearWasInvalidated();
                swatch.setPressed(pressed);
                assertTrue("pressed " + pressed, shadowOf(swatch).wasInvalidated());
            }
        }
    }

    @Test public void heightControlReadsItsPercentageOnce() throws Exception {
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity main = activity.get();
            Slider slider = main.findViewById(R.id.height_slider);
            TextView heading = (TextView) text(main.findViewById(android.R.id.content), main.getString(R.string.keyboard_height));
            assertEquals(headingText("Keyboard height", 100), heading.getText().toString());
            assertTrue(heading.isAccessibilityHeading());
            // TalkBack focuses the slider's thumb; Material speaks the label formatter there.
            AccessibilityNodeInfoCompat thumb = new AccessibilityNodeInfoCompat(
                    slider.getAccessibilityNodeProvider().createAccessibilityNodeInfo(0));
            assertEquals(spoken(main, R.string.keyboard_height, 100), thumb.getContentDescription().toString());
            assertEquals(100f, thumb.getRangeInfo().getCurrent(), 0f);
            View reset = main.findViewById(R.id.reset_height);
            assertEquals("Reset keyboard height", reset.getContentDescription().toString());
            assertFalse(reset.isEnabled());
            slider.setValue(80);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(headingText("Keyboard height", 80), heading.getText().toString());
            assertTrue(reset.isEnabled());
            assertEquals(80, new Preferences(main).heightPercent());
            reset.performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(headingText("Keyboard height", 100), heading.getText().toString());
            assertEquals(100, slider.getValue(), 0);
        }
    }

    @Test @Config(qualifiers = "de-rCH-w320dp-h650dp-mdpi")
    public void heightControlSurvivesDoubleFontScale() throws Exception {
        android.content.res.Resources r = org.robolectric.RuntimeEnvironment.getApplication().getResources();
        r.getConfiguration().fontScale = 2.0f;
        r.getDisplayMetrics().scaledDensity = r.getDisplayMetrics().density * 2f;
        try (var activity = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity main = activity.get();
            View content = main.findViewById(android.R.id.content);
            main.<Slider>findViewById(R.id.left_spacing_slider).setValue(18);
            main.<Slider>findViewById(R.id.right_spacing_slider).setValue(0);
            main.<Slider>findViewById(R.id.bottom_spacing_slider).setValue(64);
            render(content, 320, "settings-2.0-de-320");
            for (String label : new String[]{"Abstand links", "Abstand rechts", "Abstand unten"}) {
                assertBreaksOnlyBetweenWords((TextView) text(content, label));
            }
            Slider bottom = main.findViewById(R.id.bottom_spacing_slider);
            assertTrue(bottom.getWidth() >= 120);
            assertTrue(bottom.getHeight() >= 48);
            String thumb = bottom.getAccessibilityNodeProvider().createAccessibilityNodeInfo(0)
                    .getContentDescription().toString();
            assertTrue(thumb, thumb.startsWith("Abstand unten,"));
            assertTrue(thumb, thumb.endsWith("64\u00a0dp"));
            assertEquals("Unteren Abstand zurücksetzen",
                    main.findViewById(R.id.reset_bottom_spacing).getContentDescription().toString());
            assertBreaksOnlyBetweenWords((TextView) find(content, main.getString(R.string.enable_hint)));
            assertTrue("Leave room to enter a word", main.findViewById(R.id.spelling).getWidth() >= 200);
            TextView heading = (TextView) text(content, main.getString(R.string.keyboard_height));
            assertEquals(headingText("Tastaturhöhe", 100), heading.getText().toString());
            assertBreaksOnlyBetweenWords(heading);
            View reset = main.findViewById(R.id.reset_height);
            assertEquals(main.getString(R.string.reset_height), reset.getContentDescription().toString());
            assertTrue(reset.getWidth() <= 96 && reset.getHeight() <= 96);
            assertTrue(main.findViewById(R.id.height_slider).getWidth() >= 120);
            main.<Slider>findViewById(R.id.height_slider).setValue(130);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(headingText("Tastaturhöhe", 130), heading.getText().toString());
            reset.performClick();
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(100, new Preferences(main).heightPercent());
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
            assertEquals("soorsisch, used 3 times", savedRow.getContentDescription().toString());
        }
    }

    @Test public void importFailuresShowDistinctReasons() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            ChatImport imports = ReflectionHelpers.getField(activity, "imports");
            TextView status = ReflectionHelpers.getField(imports, "status");
            ExecutorService worker = ReflectionHelpers.getField(imports, "worker");
            View content = activity.findViewById(android.R.id.content);

            // An archive with two text files is ambiguous.
            Uri ambiguous = Uri.parse("content://test.provider/ambiguous.zip");
            var zipBytes = new java.io.ByteArrayOutputStream();
            try (var zip = new java.util.zip.ZipOutputStream(zipBytes)) {
                for (String name : new String[]{"a.txt", "b.txt"}) {
                    zip.putNextEntry(new java.util.zip.ZipEntry(name));
                    zip.write("14.03.26, 17:15 - Alex: hallo\n".getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                }
            }
            byte[] ambiguousBytes = zipBytes.toByteArray();
            shadowOf(activity.getContentResolver()).registerInputStreamSupplier(ambiguous,
                    () -> new ByteArrayInputStream(ambiguousBytes));
            find(content, activity.getString(R.string.pick_chat)).performClick();
            activity.onActivityResult(ChatImport.PICK, Activity.RESULT_OK, new Intent().setData(ambiguous));
            worker.submit(() -> {}).get(5, TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(activity.getString(R.string.import_ambiguous), status.getText().toString());
            assertEquals(View.VISIBLE, status.getVisibility());

            // A file with no recognizable messages shows a different reason.
            Uri noMessages = Uri.parse("content://test.provider/empty.txt");
            shadowOf(activity.getContentResolver()).registerInputStreamSupplier(noMessages,
                    () -> new ByteArrayInputStream("just some words\n".getBytes(StandardCharsets.UTF_8)));
            find(content, activity.getString(R.string.pick_chat)).performClick();
            activity.onActivityResult(ChatImport.PICK, Activity.RESULT_OK, new Intent().setData(noMessages));
            worker.submit(() -> {}).get(5, TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(activity.getString(R.string.import_no_messages), status.getText().toString());
        }
    }

    @Test public void providerIOExceptionKeepsGenericMessage() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            ChatImport imports = ReflectionHelpers.getField(activity, "imports");
            TextView status = ReflectionHelpers.getField(imports, "status");
            ExecutorService worker = ReflectionHelpers.getField(imports, "worker");
            View content = activity.findViewById(android.R.id.content);

            // A provider stream whose read() throws IOException with text matching an
            // internal reason must still show the generic message: only typed
            // ParseException maps to specific copy. The old message-switching code
            // would have matched "Export too large" and shown the wrong reason.
            Uri uri = Uri.parse("content://test.provider/tricky.txt");
            shadowOf(activity.getContentResolver()).registerInputStreamSupplier(uri, () ->
                new java.io.InputStream() {
                    @Override public int read() throws java.io.IOException {
                        throw new java.io.IOException("Export too large");
                    }
                });
            find(content, activity.getString(R.string.pick_chat)).performClick();
            activity.onActivityResult(ChatImport.PICK, Activity.RESULT_OK, new Intent().setData(uri));
            worker.submit(() -> {}).get(5, TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            assertEquals(activity.getString(R.string.no_chat), status.getText().toString());
        }
    }

    @Test public void senderMissingOnSecondPassShowsDistinctMessage() throws Exception {
        try (var controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            var activity = controller.get();
            ChatImport imports = ReflectionHelpers.getField(activity, "imports");
            TextView status = ReflectionHelpers.getField(imports, "status");
            ExecutorService worker = ReflectionHelpers.getField(imports, "worker");
            View content = activity.findViewById(android.R.id.content);

            // Pass one sees Alex; pass two (after picking Alex) sees only Bob.
            var callCount = new java.util.concurrent.atomic.AtomicInteger(0);
            Uri uri = Uri.parse("content://test.provider/changing.txt");
            shadowOf(activity.getContentResolver()).registerInputStreamSupplier(uri, () -> {
                String chat = callCount.getAndIncrement() == 0
                        ? "14.03.26, 17:15 - Alex: hallo\n"
                        : "14.03.26, 17:15 - Bob: hallo\n";
                return new ByteArrayInputStream(chat.getBytes(StandardCharsets.UTF_8));
            });
            find(content, activity.getString(R.string.pick_chat)).performClick();
            activity.onActivityResult(ChatImport.PICK, Activity.RESULT_OK, new Intent().setData(uri));
            worker.submit(() -> {}).get(5, TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            // Pass one shows the sender picker with Alex.
            AlertDialog senders = (AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull(senders);
            assertTrue(senders.isShowing());
            senders.getListView().performItemClick(null, 0, 0);
            worker.submit(() -> {}).get(5, TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            // Pass two cannot find Alex in the changed file.
            assertEquals(activity.getString(R.string.import_sender_missing),
                    status.getText().toString());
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
            assertEquals(headingText("Tastaturhöhe", 100), text(content, "Tastaturhöhe") instanceof TextView t
                    ? t.getText().toString() : null);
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

    @Test public void spellingDialogSurvivesConfigurationChange() {
        var controller = Robolectric.buildActivity(MainActivity.class).setup();
        var activity = controller.get();
        View content = activity.findViewById(android.R.id.content);
        find(content, activity.getString(R.string.prefer)).performClick();
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        EditText from = dialog.findViewById(R.id.original);
        EditText to = dialog.findViewById(R.id.preferred);
        from.setText("isch");
        to.setText("esch");
        // Simulate a configuration change: save state, destroy, recreate.
        android.os.Bundle state = new android.os.Bundle();
        controller.saveInstanceState(state);
        controller.pause().stop().destroy();
        try (var recreated = Robolectric.buildActivity(MainActivity.class).create(state).start().resume()) {
            AlertDialog restored = (AlertDialog) ShadowDialog.getLatestDialog();
            assertNotNull("dialog should be restored after rotation", restored);
            assertTrue(restored.isShowing());
            EditText restoredFrom = restored.findViewById(R.id.original);
            EditText restoredTo = restored.findViewById(R.id.preferred);
            assertEquals("isch", restoredFrom.getText().toString());
            assertEquals("esch", restoredTo.getText().toString());
        }
    }
}
