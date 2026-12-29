package ch.lkm.soorsi;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.KeyguardManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Looper;
import android.os.PersistableBundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

/** The clipboard list with a Copywraith server. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 31, qualifiers = "w360dp-h800dp-mdpi")
public class SharedClipsTest {
    private FakeCopywraith server;
    private ServiceController<SoorsiService> controller;
    private SoorsiService ime;
    private Preferences prefs;
    private Keyboard keyboard;
    private EditText editor;
    private EditorInfo info;
    private ClipboardManager clipboard;

    @Before public void open() throws Exception {
        server = new FakeCopywraith();
        controller = Robolectric.buildService(SoorsiService.class).create();
        ime = controller.get();
        prefs = new Preferences(ime);
        ExecutorService loader = ReflectionHelpers.getField(ime, "loader");
        loader.submit(() -> {}).get(10, TimeUnit.SECONDS);
        idle();
        clipboard = ime.getSystemService(ClipboardManager.class);
        keyboard = (Keyboard) ime.onCreateInputView();
        editor = new EditText(ime);
        info = new EditorInfo();
        editor.setInputType(InputType.TYPE_CLASS_TEXT);
        ReflectionHelpers.setField(ime, "mStartedInputConnection", editor.onCreateInputConnection(info));
        field();
    }

    @After public void close() {
        if (server.hold != null) server.hold.countDown();
        controller.destroy();
        server.close();
    }

    private void idle() { shadowOf(Looper.getMainLooper()).idle(); }

    /** Lets every exchange with the server finish, including those that follow from another. */
    private void settle() throws Exception {
        for (int i = 0; i < 4; i++) {
            idle();
            network().submit(() -> {}).get(30, TimeUnit.SECONDS);
        }
        idle();
    }

    private ExecutorService network() {
        return ReflectionHelpers.getField(ReflectionHelpers.getField(ReflectionHelpers.getField(ime, "clips"), "shared"), "network");
    }

    private void pass(long millis) throws Exception {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
        settle();
    }

    private void field() {
        ime.onStartInput(info, false);
        ime.onStartInputView(info, false);
        idle();
    }

    private void connect() throws Exception {
        prefs.setCopywraith(server.client());
        settle();
    }

    private void copy(String text) throws Exception {
        pass(1200);
        clipboard.setPrimaryClip(ClipData.newPlainText("", text));
        settle();
    }

    private View find(View root, String name) {
        if (root.getVisibility() != View.VISIBLE) return null;
        if (name.contentEquals(String.valueOf(root.getContentDescription()))) return root;
        if (root instanceof TextView view && name.contentEquals(view.getText())) return root;
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View match = find(group.getChildAt(i), name);
                if (match != null) return match;
            }
        }
        return null;
    }

    private String text(int id, Object... values) { return ime.getString(id, values); }
    private boolean shown(int id, Object... values) { return find(keyboard, text(id, values)) != null; }

    private void tap(String name) throws Exception {
        View key = find(keyboard, name);
        assertNotNull(name, key);
        assertTrue(name, key.performClick());
        settle();
    }

    private void openClipboard() throws Exception {
        tap(text(R.string.clipboard));
        pass(300);
    }

    /** The listed texts. A star marks a pin, a plus a text that has no × because it is starred on the server. */
    private List<String> cards() {
        List<String> result = new ArrayList<>();
        ViewGroup grid = ReflectionHelpers.getField(ReflectionHelpers.getField(keyboard, "panel"), "grid");
        for (int i = 0; i < grid.getChildCount(); i++) {
            ViewGroup card = (ViewGroup) grid.getChildAt(i);
            boolean pinned = card.getChildAt(1).getContentDescription().toString().startsWith("Unpin");
            boolean removable = card.getChildAt(2).getVisibility() == View.VISIBLE;
            result.add(((TextView) card.getChildAt(0)).getText() + (pinned ? "*" : removable ? "" : "+"));
        }
        return result;
    }

    @Test public void nothingGoesOnlineUntilAServerIsConnected() throws Exception {
        copy("before");
        openClipboard();
        tap(text(R.string.remove, "before"));
        pass(Clips.KEEP);
        assertEquals(List.of(), server.requests);
        // Connecting passes on what is copied from then on, not what was there.
        tap(text(R.string.close_clipboard));
        copy("earlier");
        connect();
        assertEquals(List.of(), server.requests);
        copy("later");
        assertEquals(List.of("later"), server.texts());
    }

    @Test public void copiesFromOtherDevicesJoinTheList() throws Exception {
        connect();
        server.put("on the Mac", 60_000);
        server.put("long ago", 9_000_000);
        copy("on the phone");
        openClipboard();
        assertEquals(List.of("on the phone", "on the Mac", "long ago"), cards());
        assertEquals(List.of("on the phone", "on the Mac", "long ago"), server.texts());
        tap("on the Mac");
        assertEquals("on the Mac", editor.getText().toString());
        assertTrue("back to the letters", find(keyboard, "q") != null);
    }

    @Test public void copiesInQuickSuccessionKeepTheirOrder() throws Exception {
        connect();
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(170));
            clipboard.setPrimaryClip(ClipData.newPlainText("", "copy " + i));
            settle();
            expected.add(0, "copy " + i);
        }
        openClipboard();
        assertEquals(expected, cards());
    }

    @Test public void copyingTheSameTextElsewhereMovesItUp() throws Exception {
        connect();
        copy("again");
        copy("last");
        pass(10_000);
        server.client().add("again");
        openClipboard();
        assertEquals(List.of("again", "last"), cards());
    }

    @Test public void aNewCopyElsewhereLeadsBeforeThePins() throws Exception {
        connect();
        copy("address");
        copy("older");
        openClipboard();
        tap(text(R.string.pin, "address"));
        assertEquals(List.of("older", "address*"), cards());
        pass(60_000);
        server.put("from the Mac", 0);
        pass(Shared.WATCH);
        assertEquals(List.of("from the Mac", "address*", "older"), cards());
    }

    @Test public void privateTextNeverLeavesThePhone() throws Exception {
        connect();
        ClipData secret = ClipData.newPlainText("", "hunter2");
        PersistableBundle extras = new PersistableBundle();
        extras.putBoolean(Clips.SENSITIVE, true);
        secret.getDescription().setExtras(extras);
        clipboard.setPrimaryClip(secret);
        settle();
        info.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        field();
        copy("incognito");
        info.imeOptions = 0;
        int type = info.inputType;
        info.inputType = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
        field();
        copy("password");
        info.inputType = type;
        field();
        copy("x".repeat(Clips.MAX_LENGTH + 1));
        prefs.setClipboard(false);
        copy("history off");
        openClipboard();
        settle();
        assertEquals(List.of(), server.requests);
    }

    @Test public void aCopyOnTheLockedPhoneStaysHere() throws Exception {
        connect();
        KeyguardManager keyguard = (KeyguardManager) ime.getSystemService(Context.KEYGUARD_SERVICE);
        shadowOf(keyguard).setIsDeviceLocked(true);
        // Android hides the clipboard now. Some phones might not.
        copy("on the lock screen");
        assertEquals(List.of(), server.requests);
        shadowOf(keyguard).setIsDeviceLocked(false);
        openClipboard();
        assertEquals(List.of(), cards());
        assertEquals(List.of(), server.texts());
    }

    @Test public void theOpenListFollowsTheHistorySetting() throws Exception {
        connect();
        server.put("on the Mac", 1000);
        openClipboard();
        assertEquals(List.of("on the Mac"), cards());
        server.hold = new CountDownLatch(1);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Shared.WATCH));
        prefs.setClipboard(false);
        server.hold.countDown();
        settle();
        int off = server.requests.size();
        pass(60_000);
        assertEquals(off, server.requests.size());
        Shared shared = ReflectionHelpers.getField(ReflectionHelpers.getField(ime, "clips"), "shared");
        assertEquals("forgotten, even what was on its way", List.of(), shared.entries());
        prefs.setClipboard(true);
        settle();
        assertEquals(List.of("on the Mac"), cards());
        assertTrue(server.requests.size() > off);
    }

    @Test public void turningTheHistoryBackOnFollowsTheServerAgain() throws Exception {
        connect();
        server.put("on the Mac", 1000);
        prefs.setClipboard(false);
        openClipboard();
        assertEquals(List.of(), cards());
        assertEquals(List.of(), server.requests);
        tap(text(R.string.turn_on));
        assertEquals(List.of("on the Mac"), cards());
    }

    @Test public void removingDeletesFromTheServer() throws Exception {
        connect();
        server.put("on the Mac", 1000);
        copy("on the phone");
        copy("sk-looks-like-a-key");
        openClipboard();
        assertEquals(List.of("sk-looks-like-a-key", "on the phone", "on the Mac"), cards());
        for (String text : cards()) tap(text(R.string.remove, text));
        assertEquals(List.of(), cards());
        assertEquals(List.of(), server.texts());
        pass(Shared.WATCH);
        assertEquals(List.of(), cards());
    }

    @Test public void starredTextIsSafeFromTheCross() throws Exception {
        connect();
        copy("address");
        server.put("template", 5000).put("starred", true);
        openClipboard();
        assertEquals(List.of("address", "template+"), cards());
        // Starred on another device after this phone passed it on.
        server.put("address", 0);
        server.client().delete("ID0");
        copy("other");
        assertEquals(List.of("other", "address", "template+"), cards());
    }

    @Test public void aTextStarredSinceItWasPassedOnIsNotDeleted() throws Exception {
        connect();
        copy("address");
        Shared shared = ReflectionHelpers.getField(ReflectionHelpers.getField(ime, "clips"), "shared");
        openClipboard();
        List<Copywraith.Entry> listed = new ArrayList<>();
        for (Copywraith.Entry entry : shared.entries()) listed.add(new Copywraith.Entry(entry.id(), entry.text(), entry.time(), true));
        ReflectionHelpers.setField(shared, "entries", listed);
        shared.remove("address");
        settle();
        assertEquals(List.of("address"), server.texts());
    }

    @Test public void aTextStarredJustBeforeTheCrossIsNotDeleted() throws Exception {
        connect();
        copy("address");
        Clips clips = ReflectionHelpers.getField(ime, "clips");
        server.hold = new CountDownLatch(1);
        clips.watch(true);
        clips.remove("address");
        server.star("address");
        server.hold.countDown();
        settle();
        assertEquals(List.of("address"), server.texts());
        assertFalse(server.requests.toString(), server.requests.contains("DELETE /api/entries/ID0"));
    }

    @Test public void disconnectingStopsCopiesOnTheirWay() throws Exception {
        connect();
        server.refuse = 503;
        copy("first");
        copy("second");
        server.refuse = 0;
        int before = server.requests.size();
        server.hold = new CountDownLatch(1);
        Clips clips = ReflectionHelpers.getField(ime, "clips");
        clips.watch(true);
        idle();
        while (server.requests.size() == before) Thread.sleep(5);
        prefs.setCopywraith(null);
        server.hold.countDown();
        settle();
        assertEquals(List.of("first"), server.texts());
    }

    @Test public void removingWhileItIsOnItsWayStillDeletesIt() throws Exception {
        connect();
        server.hold = new CountDownLatch(1);
        clipboard.setPrimaryClip(ClipData.newPlainText("", "oops"));
        idle();
        Clips clips = ReflectionHelpers.getField(ime, "clips");
        clips.remove("oops");
        server.hold.countDown();
        settle();
        assertTrue(server.requests.toString(), server.requests.contains("DELETE /api/entries/ID0"));
        assertEquals(List.of(), server.texts());
    }

    @Test public void aCopyThatExpiresOnItsWayStaysOnTheServer() throws Exception {
        connect();
        server.hold = new CountDownLatch(1);
        clipboard.setPrimaryClip(ClipData.newPlainText("", "slow"));
        idle();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Clips.KEEP));
        clipboard.setPrimaryClip(ClipData.newPlainText("", "next"));
        idle();
        server.hold.countDown();
        settle();
        assertEquals(List.of("next", "slow"), server.texts());
    }

    @Test public void copiesWaitForTheServer() throws Exception {
        connect();
        server.refuse = 503;
        copy("first");
        copy("second");
        assertEquals(List.of(), server.texts());
        server.refuse = 0;
        pass(29_000);
        assertEquals("waits half a minute", List.of(), server.texts());
        pass(2_000);
        assertEquals(List.of("second", "first"), server.texts());
        int done = server.requests.size();
        pass(Clips.KEEP);
        assertEquals("nothing left to do", done, server.requests.size());
    }

    @Test public void waitingCopiesAreForgottenAfterAnHour() throws Exception {
        connect();
        server.refuse = 503;
        copy("stale");
        pass(Clips.KEEP);
        server.refuse = 0;
        int tries = server.requests.size();
        assertTrue("backs off: " + tries, tries < 12);
        pass(Clips.KEEP);
        assertEquals(List.of(), server.texts());
        assertEquals(tries, server.requests.size());
    }

    @Test public void aChangedPasswordStopsTheRetriesAndSaysSo() throws Exception {
        connect();
        server.refuse = 401;
        copy("kept here");
        int tries = server.requests.size();
        pass(Clips.KEEP / 2);
        assertEquals("each wrong password costs the server a slow check", tries, server.requests.size());
        openClipboard();
        assertEquals(List.of("kept here"), cards());
        assertTrue(shown(R.string.copywraith_denied));
        tries = server.requests.size();
        pass(Clips.KEEP / 4);
        assertEquals("nor does an open list ask again and again", tries, server.requests.size());
        server.refuse = 0;
        tap(text(R.string.close_clipboard));
        openClipboard();
        assertFalse(shown(R.string.copywraith_denied));
        assertEquals(List.of("kept here"), server.texts());
    }

    @Test public void aServerOutOfReachLeavesTheLocalList() throws Exception {
        connect();
        copy("here");
        server.close();
        openClipboard();
        assertEquals(List.of("here"), cards());
        assertTrue(shown(R.string.copywraith_unreachable));
        tap(text(R.string.remove, "here"));
        assertTrue(shown(R.string.copywraith_unreachable));
        assertFalse(shown(R.string.clips_empty_everywhere));
    }

    @Test public void theListIsFollowedOnlyWhileItIsOpen() throws Exception {
        connect();
        openClipboard();
        assertTrue(shown(R.string.clips_empty_everywhere));
        int first = server.requests.size();
        for (int i = 0; i < 3; i++) pass(Shared.WATCH);
        assertTrue(server.requests.size() >= first + 2);
        tap(text(R.string.close_clipboard));
        int closed = server.requests.size();
        pass(60_000);
        assertEquals(closed, server.requests.size());
        openClipboard();
        ime.onFinishInputView(false);
        settle();
        int hidden = server.requests.size();
        pass(60_000);
        assertEquals(hidden, server.requests.size());
    }

    @Test public void aTapRightAfterTheCardsMovedDoesNothing() throws Exception {
        connect();
        copy("mine");
        openClipboard();
        server.put("theirs", 0);
        // The answer has to come after the clock moved, or the wait is over before the tap.
        server.hold = new CountDownLatch(1);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Shared.WATCH));
        server.hold.countDown();
        settle();
        assertEquals(2, cards().size());
        tap("theirs");
        tap(text(R.string.remove, "mine"));
        assertEquals("", editor.getText().toString());
        assertEquals(2, cards().size());
        // A poll that brings nothing new does not get in the way.
        pass(Shared.WATCH);
        tap("theirs");
        assertEquals("theirs", editor.getText().toString());
    }

    @Test public void aLockedPhoneShowsAndFetchesNothing() throws Exception {
        connect();
        server.put("on the Mac", 0);
        shadowOf((KeyguardManager) ime.getSystemService(Context.KEYGUARD_SERVICE)).setIsDeviceLocked(true);
        openClipboard();
        assertEquals(List.of(), cards());
        assertEquals(List.of(), server.requests);
    }

    @Test public void clearingIsOnlyForTheLocalList() throws Exception {
        copy("one");
        openClipboard();
        assertTrue(shown(R.string.clear_clips));
        tap(text(R.string.close_clipboard));
        connect();
        openClipboard();
        assertFalse(shown(R.string.clear_clips));
    }

    @Test public void disconnectingForgetsTheOtherDevices() throws Exception {
        connect();
        server.put("on the Mac", 60_000);
        copy("here");
        openClipboard();
        assertEquals(List.of("here", "on the Mac"), cards());
        prefs.setCopywraith(null);
        settle();
        assertEquals(List.of("here"), cards());
        int done = server.requests.size();
        copy("alone");
        pass(60_000);
        assertEquals(done, server.requests.size());
        assertEquals(List.of("here", "on the Mac"), server.texts());
    }

    @Test public void anotherServerStartsAfresh() throws Exception {
        connect();
        server.put("old server", 0);
        openClipboard();
        try (FakeCopywraith other = new FakeCopywraith()) {
            other.put("new server", 0);
            server.hold = new CountDownLatch(1);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(Shared.WATCH));
            prefs.setCopywraith(other.client());
            idle();
            server.hold.countDown();
            settle();
            assertEquals(List.of("new server"), cards());
        }
    }
}
