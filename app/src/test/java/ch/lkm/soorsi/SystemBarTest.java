package ch.lkm.soorsi;

import static android.view.View.MeasureSpec.*;
import static android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
import static org.junit.Assert.*;
import static org.robolectric.RuntimeEnvironment.getApplication;

import android.app.Activity;
import android.graphics.Insets;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.FrameLayout;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import ch.lkm.soorsi.Preferences.Size;

/** Since Android 15 the system bar lies inside the keyboard's window. The keys have to end above it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, qualifiers="w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SystemBarTest {
    private static final int BAR = 48;
    // With gestures Android reports the whole bar as a caption bar, and only half of it as navigation bar.
    private static final WindowInsets GESTURES = bars(24, BAR), NONE = bars(0, 0);
    private static final Set<KeyTheme> LIGHT = EnumSet.of(KeyTheme.MEMPHIS, KeyTheme.BUBBLEGUM, KeyTheme.CLASSIC);

    private static WindowInsets bars(int navigation, int caption) {
        return new WindowInsets.Builder()
                .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, navigation))
                .setInsets(WindowInsets.Type.captionBar(), Insets.of(0, 0, 0, caption)).build();
    }

    private static Keyboard keyboard() {
        Keyboard.Listener nobody = (Keyboard.Listener) Proxy.newProxyInstance(Keyboard.class.getClassLoader(),
                new Class[]{Keyboard.Listener.class}, (proxy, method, args) -> null);
        Keyboard board = new Keyboard(getApplication(), nobody,
                new Clips(getApplication(), new Preferences(getApplication()), () -> {}, () -> {}));
        board.start(false, true, EditorInfo.IME_ACTION_SEND, false);
        return board;
    }

    private static void layOut(Keyboard board, int width, int heightSpec) {
        board.measure(makeMeasureSpec(width, EXACTLY), heightSpec);
        board.layout(0, 0, width, board.getMeasuredHeight());
    }

    private static void layOut(Keyboard board, int width) { layOut(board, width, makeMeasureSpec(0, UNSPECIFIED)); }

    private static List<Integer> rows(Keyboard board) {
        List<Integer> heights = new ArrayList<>();
        for (int i = 0; i < board.rowCount(); i++) heights.add(board.getChildAt(i).getHeight());
        return heights;
    }

    /** The space between the last row of keys and the bottom of the view. */
    private static int below(Keyboard board) {
        return board.getHeight() - board.getChildAt(board.rowCount() - 1).getBottom();
    }

    @Test public void keysEndAboveTheBarAndKeepTheirSize() {
        Keyboard board = keyboard();
        for (boolean numbers : new boolean[]{false, true}) {
            board.start(numbers, true, EditorInfo.IME_ACTION_SEND, false);
            board.dispatchApplyWindowInsets(NONE);
            layOut(board, 360);
            int height = board.getHeight(), gap = below(board);
            List<Integer> rows = rows(board);
            board.dispatchApplyWindowInsets(GESTURES);
            layOut(board, 360);
            assertEquals(gap + BAR, below(board));
            assertEquals(height + BAR, board.getHeight());
            assertEquals(rows, rows(board));
            // Three buttons, or the taskbar of a tablet.
            board.dispatchApplyWindowInsets(bars(60, 0));
            layOut(board, 360);
            assertEquals(gap + 60, below(board));
            assertEquals(height + 60, board.getHeight());
            assertEquals(rows, rows(board));
            // For example after turning the phone, when the three buttons move to the side.
            board.dispatchApplyWindowInsets(NONE);
            layOut(board, 360);
            assertEquals(gap, below(board));
            assertEquals(height, board.getHeight());
        }
    }

    @Test public void theChosenHeightAndSpacingStay() {
        new Preferences(getApplication()).setSize(Size.BOTTOM, 20);
        Keyboard board = keyboard();
        board.applyHeight(80);
        layOut(board, 360);
        int height = board.getHeight();
        List<Integer> rows = rows(board);
        assertEquals(20, below(board));
        board.dispatchApplyWindowInsets(GESTURES);
        layOut(board, 360);
        assertEquals(20 + BAR, below(board));
        assertEquals(height + BAR, board.getHeight());
        assertEquals(rows, rows(board));
        board.applyHeight(130);
        layOut(board, 360);
        assertEquals(20 + BAR, below(board));
        assertTrue(rows(board).get(2) > rows.get(2));
    }

    @Test public void aShortWindowGivesUpSpacingBeforeTheBar() {
        new Preferences(getApplication()).setSize(Size.BOTTOM, 64);
        Keyboard board = keyboard();
        board.dispatchApplyWindowInsets(GESTURES);
        // 174 dp for the smallest rows, 48 for the bar and 16 of the chosen 64 for the spacing.
        layOut(board, 360, makeMeasureSpec(238, AT_MOST));
        assertEquals(238, board.getHeight());
        assertEquals(16 + BAR, below(board));
        layOut(board, 360, makeMeasureSpec(200, AT_MOST));
        assertEquals(200, board.getHeight());
        assertEquals(BAR, below(board));
    }

    // Older versions leave the bar out of the screen height. Everything that depends on that height
    // has to come out the same, or the tallest keyboard would leave no room for the text field.
    @Test public void landscapeMatchesAScreenWithoutTheBar() {
        for (int percent : new int[]{100, 130}) {
            RuntimeEnvironment.setQualifiers("w914dp-h363dp-land-mdpi");
            Keyboard older = keyboard();
            older.applyHeight(percent);
            layOut(older, 914);
            RuntimeEnvironment.setQualifiers("w914dp-h411dp-land-mdpi");
            Keyboard board = keyboard();
            board.applyHeight(percent);
            board.dispatchApplyWindowInsets(GESTURES);
            layOut(board, 914);
            assertEquals(rows(older), rows(board));
            assertEquals(older.getHeight() + BAR, board.getHeight());
            assertTrue("room for the text field", 411 - board.getHeight() > 100);
        }
    }

    @Test @Config(sdk=31) public void olderVersionsAlreadyKeepTheBarBelowTheView() {
        Keyboard board = keyboard();
        layOut(board, 360);
        int height = board.getHeight(), gap = below(board);
        board.dispatchApplyWindowInsets(GESTURES);
        layOut(board, 360);
        assertEquals(height, board.getHeight());
        assertEquals(gap, below(board));
        // The bar is black there, whatever the theme.
        try (var window = Robolectric.buildActivity(Activity.class).setup()) {
            content(window.get()).addView(board);
            board.applyTheme(KeyTheme.BUBBLEGUM);
            assertFalse(darkIcons(window.get()));
        }
    }

    // The window doesn't repeat its bars for a view that comes later, such as after turning the phone.
    @Test public void aNewKeyboardAsksForTheBars() {
        try (var window = Robolectric.buildActivity(Activity.class).setup()) {
            int[] asked = {0};
            FrameLayout place = new FrameLayout(window.get()) {
                @Override public void requestFitSystemWindows() {
                    asked[0]++;
                    super.requestFitSystemWindows();
                }
            };
            window.get().setContentView(place);
            asked[0] = 0;
            place.addView(keyboard());
            assertTrue(asked[0] > 0);
        }
    }

    @Test public void theIconsOnTheBarStandOutFromEveryTheme() {
        try (var window = Robolectric.buildActivity(Activity.class).setup()) {
            // A new keyboard also corrects what the last one left behind.
            for (KeyTheme theme : List.of(KeyTheme.MEMPHIS, KeyTheme.SKULL, KeyTheme.CLASSIC, KeyTheme.SUNSET, KeyTheme.BUBBLEGUM)) {
                new Preferences(getApplication()).setTheme(theme);
                content(window.get()).removeAllViews();
                content(window.get()).addView(keyboard());
                assertEquals(theme.name(), LIGHT.contains(theme), darkIcons(window.get()));
            }
            // Choosing a theme while the keyboard is open.
            Keyboard board = (Keyboard) content(window.get()).getChildAt(0);
            for (KeyTheme theme : List.of(KeyTheme.SUNSET, KeyTheme.CLASSIC, KeyTheme.SKULL, KeyTheme.MEMPHIS)) {
                board.applyTheme(theme);
                assertEquals(theme.name(), LIGHT.contains(theme), darkIcons(window.get()));
            }
        }
    }

    @Test @Config(qualifiers="w360dp-h800dp-night-mdpi") public void theClassicThemeHasLightIconsAtNight() {
        new Preferences(getApplication()).setTheme(KeyTheme.CLASSIC);
        try (var window = Robolectric.buildActivity(Activity.class).setup()) {
            content(window.get()).addView(keyboard());
            assertFalse(darkIcons(window.get()));
            ((Keyboard) content(window.get()).getChildAt(0)).applyTheme(KeyTheme.MEMPHIS);
            assertTrue(darkIcons(window.get()));
        }
    }

    private static ViewGroup content(Activity activity) { return activity.findViewById(android.R.id.content); }

    private static boolean darkIcons(Activity activity) {
        return (activity.getWindow().getInsetsController().getSystemBarsAppearance() & APPEARANCE_LIGHT_NAVIGATION_BARS) != 0;
    }
}
