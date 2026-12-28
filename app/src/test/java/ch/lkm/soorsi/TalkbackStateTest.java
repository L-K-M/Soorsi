package ch.lkm.soorsi;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.Context;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

/** What TalkBack reads when the shift state or the visible layer changes. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=31, qualifiers="w360dp-h800dp-mdpi")
public class TalkbackStateTest {
    private ServiceController<SoorsiService> controller;
    private ActivityController<Activity> window;
    private SoorsiService ime;
    private Keyboard keyboard;
    private AccessibilityManager manager;

    @Before public void setUp() throws Exception {
        controller = Robolectric.buildService(SoorsiService.class).create();
        ime = controller.get();
        ExecutorService loader = ReflectionHelpers.getField(ime, "loader");
        loader.submit(() -> {}).get(10, TimeUnit.SECONDS);
        shadowOf(Looper.getMainLooper()).idle();
        keyboard = (Keyboard) ime.onCreateInputView();
        EditText editor = new EditText(ime);
        android.view.inputmethod.EditorInfo info = new android.view.inputmethod.EditorInfo();
        editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        ReflectionHelpers.setField(ime, "mStartedInputConnection", editor.onCreateInputConnection(info));
        ime.onStartInputView(info, false);
        // Announcements need a view hierarchy and an enabled accessibility service.
        window = Robolectric.buildActivity(Activity.class).setup();
        ((FrameLayout) window.get().findViewById(android.R.id.content)).addView(keyboard);
        manager = (AccessibilityManager) ime.getSystemService(Context.ACCESSIBILITY_SERVICE);
        shadowOf(manager).setEnabled(true);
    }

    private int count() { return shadowOf(manager).getSentAccessibilityEvents().size(); }

    @After public void stop() {
        window.close();
        controller.destroy();
    }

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

    private View key(String name) {
        View key = find(keyboard, name);
        assertNotNull(name, key);
        return key;
    }

    private List<String> announcementsSince(int from) {
        List<String> spoken = new ArrayList<>();
        List<AccessibilityEvent> events = shadowOf(manager).getSentAccessibilityEvents();
        for (int i = from; i < events.size(); i++) {
            AccessibilityEvent event = events.get(i);
            if (event.getEventType() == AccessibilityEvent.TYPE_ANNOUNCEMENT) spoken.add(event.getText().toString());
        }
        return spoken;
    }

    @Test public void layerChangesAreAnnouncedOnlyWhenTheUserSwitches() {
        int start = count();
        keyboard.start(false, true, android.view.inputmethod.EditorInfo.IME_ACTION_DONE, false);
        assertTrue(announcementsSince(start).isEmpty());
        assertTrue(key("?123").performClick());
        assertEquals(List.of("[Numbers and symbols]"), announcementsSince(start));
        int more = count();
        assertTrue(key("=<").performClick());
        assertEquals(List.of("[More symbols]"), announcementsSince(more));
        int back = count();
        assertTrue(key("123").performClick());
        assertEquals(List.of("[Numbers and symbols]"), announcementsSince(back));
        assertTrue(key("ABC").performClick());
        assertEquals(List.of("[Numbers and symbols]", "[Letters]"), announcementsSince(back));
        assertTrue(key("?123").performClick());
        int space = count();
        assertTrue(key(ime.getString(R.string.space)).performClick());
        assertEquals(List.of("[Letters]"), announcementsSince(space));
    }

    @Test public void shiftReadsAsOnAndOff() {
        View shift = key(ime.getString(R.string.shift));
        assertEquals("Off", String.valueOf(shift.createAccessibilityNodeInfo().getStateDescription()));
        assertTrue(shift.performClick());
        assertEquals("On", String.valueOf(shift.createAccessibilityNodeInfo().getStateDescription()));
        assertEquals(ime.getString(R.string.shift), shift.getContentDescription());
        assertTrue(key(ime.getString(R.string.space)).performClick());
        assertEquals("Off", String.valueOf(shift.createAccessibilityNodeInfo().getStateDescription()));
        assertTrue(shift.performClick());
        assertTrue(shift.performClick());
        assertEquals(ime.getString(R.string.caps), shift.getContentDescription());
        assertEquals("On", String.valueOf(shift.createAccessibilityNodeInfo().getStateDescription()));
        assertEquals("H", ((TextView) key("H")).getText().toString());
        keyboard.autoShift(false);
        assertEquals("On", String.valueOf(shift.createAccessibilityNodeInfo().getStateDescription()));
    }

    @Test @Config(sdk=28)
    public void olderReleasesReadTheCheckedStateInstead() {
        View shift = key(ime.getString(R.string.shift));
        AccessibilityNodeInfo off = shift.createAccessibilityNodeInfo();
        assertTrue(off.isCheckable());
        assertFalse(off.isChecked());
        assertTrue(shift.performClick());
        AccessibilityNodeInfo on = shift.createAccessibilityNodeInfo();
        assertTrue(on.isCheckable());
        assertTrue(on.isChecked());
        assertTrue(key(ime.getString(R.string.space)).performClick());
        assertFalse(shift.createAccessibilityNodeInfo().isChecked());
    }

    @Test @Config(qualifiers="de-rCH-w360dp-h800dp-mdpi")
    public void germanStates() {
        View shift = key(ime.getString(R.string.shift));
        assertEquals("Aus", String.valueOf(shift.createAccessibilityNodeInfo().getStateDescription()));
        int start = count();
        assertTrue(shift.performClick());
        assertEquals("Ein", String.valueOf(shift.createAccessibilityNodeInfo().getStateDescription()));
        assertTrue(key("?123").performClick());
        assertEquals(List.of("[" + ime.getString(R.string.symbols) + "]"), announcementsSince(start));
    }

    @Test public void otherKeysKeepTheirPlainState() {
        for (String name : new String[]{"a", "1", ime.getString(R.string.backspace), ime.getString(R.string.choose)}) {
            AccessibilityNodeInfo node = key(name).createAccessibilityNodeInfo();
            assertFalse(name, node.isCheckable());
            assertEquals(name, null, node.getStateDescription());
        }
    }
}
