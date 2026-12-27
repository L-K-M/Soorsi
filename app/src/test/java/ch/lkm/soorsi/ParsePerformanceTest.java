package ch.lkm.soorsi;

import static org.junit.Assert.*;

import java.lang.reflect.Method;
import org.junit.Assume;
import org.junit.Test;

/**
 * Guards the cost of reading the text before the cursor, which happens on every keystroke.
 * The ceilings are generous against a measured baseline; they are not micro-benchmarks.
 */
public class ParsePerformanceTest {
    // The longest window the keyboard ever hands to the engine.
    private static final String CONTEXT = window();

    private static String window() {
        StringBuilder head = new StringBuilder("Ech ha ");
        while (head.length() < 83) head.append("immer wieder ");
        // Right-align the last 83 characters so the window starts mid-word, as a real cursor does.
        return head.substring(head.length() - 83) + "hüt und de no";
    }

    private interface Action { void run(); }

    // Unit tests compile against android.jar, which has no java.lang.management, so the HotSpot
    // allocation counter is reached by reflection. Returns -1 where it is unavailable.
    private static long allocated(Action action) {
        try {
            Object bean = Class.forName("java.lang.management.ManagementFactory")
                    .getMethod("getThreadMXBean").invoke(null);
            Method bytes = Class.forName("com.sun.management.ThreadMXBean")
                    .getMethod("getThreadAllocatedBytes", long.class);
            long id = Thread.currentThread().getId();
            long before = (Long) bytes.invoke(bean, id);
            action.run();
            return (Long) bytes.invoke(bean, id) - before;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return -1;
        }
    }

    @Test public void longContextStillYieldsTheLastTwoWords() {
        assertEquals(96, CONTEXT.length());
        Prediction.Context context = Prediction.Context.parse(CONTEXT);
        assertEquals("und", context.older());
        assertEquals("de", context.previous());
        assertEquals("no", context.prefix());
    }

    @Test public void everyBoundaryShapeIsParsedAsBefore() {
        Prediction.Context context = Prediction.Context.parse("Hoi, chunsch hüt? I can't say…");
        assertEquals("can't", context.older());
        assertEquals("say", context.previous());
        assertEquals("", context.prefix());
        context = Prediction.Context.parse("Ech ha grad s Update installiert");
        assertEquals("s", context.older());
        assertEquals("update", context.previous());
        assertEquals("installiert", context.prefix());
        // The word being typed keeps its capital, the two before it are folded.
        assertEquals("Update", Prediction.Context.parse("Ech ha grad s Update").prefix());
        assertEquals("can't", Prediction.Context.parse("I can't").prefix());
        assertEquals("hüt", Prediction.Context.parse("hüt ").previous());
        assertEquals("", Prediction.Context.parse("hüt ").prefix());
        assertEquals("", Prediction.Context.parse("").prefix());
        assertEquals("morning", Prediction.Context.parse("good morning 🌄 ").previous());
    }

    @Test public void parsingALongWindowAllocatesLittle() {
        Assume.assumeTrue(allocated(() -> { }) >= 0);
        for (int i = 0; i < 2000; i++) Prediction.Context.parse(CONTEXT);
        long bytes = Long.MAX_VALUE;
        for (int round = 0; round < 5; round++) {
            bytes = Math.min(bytes, allocated(() -> {
                for (int i = 0; i < 100; i++) Prediction.Context.parse(CONTEXT);
            }) / 100);
        }
        System.out.printf("Context.parse on %d characters: %d bytes%n", CONTEXT.length(), bytes);
        assertTrue("parse allocated " + bytes + " bytes", bytes < 600);
    }

    @Test public void parsingALongWindowStaysCheap() {
        for (int i = 0; i < 20000; i++) Prediction.Context.parse(CONTEXT);
        long best = Long.MAX_VALUE;
        for (int round = 0; round < 5; round++) {
            long start = System.nanoTime();
            for (int i = 0; i < 20000; i++) Prediction.Context.parse(CONTEXT);
            best = Math.min(best, System.nanoTime() - start);
        }
        double micros = best / 20000.0 / 1000;
        System.out.printf("Context.parse warm: %.2f us%n", micros);
        assertTrue("parse took " + micros + " us", micros < 20);
    }
}
