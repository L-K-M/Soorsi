package ch.lkm.soorsi;

import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Replays synthetic messages through the typing engine and prints time and allocation per
 * operation: model construction, one keystroke, short prefixes, replacement suggestions,
 * automatic corrections, dictionary lookups and context parsing.
 *
 * <p>Only the engine classes are compiled here, so nothing below needs Android. Run it with
 * {@code python3 tools/latency.py}; the script supplies JDK 17 and the checked-in assets.
 */
public final class Bench {
    /** Synthetic messages, one per language mix the keyboard is meant for. */
    private static final String[][] MESSAGES = {
            {"dialect", "Ech ha grad s Update vo de Soorsi App gschribe und es funktioniert guet"},
            {"german", "Ich habe das Update installiert und es funktioniert gut"},
            {"english", "Can you send me the report before the meeting tomorrow morning"},
            {"mixed", "Chunsch du morn zum Meeting mit em Laptop oder schaffsch derhei"},
    };
    private static final String[] REPLACEMENTS = {
            "Update", "funktioniert", "report", "meeting", "Soorsi", "gschribe", "Laptop",
    };
    private static final String[][] CORRECTIONS = {
            {"wvag", "what"}, {"vool", "cool"}, {"Rechung", "Rechnung"},
            {"funktgoniert", "funktioniert"}, {"gschrebe", "gschribe"},
    };
    private static final String[] PREFIXES = {"a", "s", "e", "we", "wa", "gu", "Rechnung"};
    private static final int LEARNED = 300;

    public static void main(String[] args) throws Exception {
        Path assets = Path.of(args.length > 0 ? args[0] : "app/src/main/assets");
        System.out.println("# Soorsi typing engine latency");
        System.out.println("java " + System.getProperty("java.version")
                + ", os " + System.getProperty("os.name") + " " + System.getProperty("os.arch")
                + ", cpus " + Runtime.getRuntime().availableProcessors());
        System.out.println("assets " + assets.toAbsolutePath().normalize()
                + ", " + LEARNED + " synthetic learned words, allocations via ThreadMXBean");
        System.out.println();

        long baseline = heapAfterGc();
        System.out.println("## Startup (model construction)");
        Prediction model = null;
        for (int i = 0; i < 5; i++) {
            long allocated = allocated();
            long started = System.nanoTime();
            Prediction loaded = load(assets);
            long nanos = System.nanoTime() - started;
            if (i == 0) {
                model = loaded;
                System.out.printf(Locale.ROOT, "cold:  %8.2f ms  %8.2f MB allocated%n",
                        nanos / 1e6, (allocated() - allocated) / 1e6);
            } else {
                System.out.printf(Locale.ROOT, "warm:  %8.2f ms  %8.2f MB allocated%n",
                        nanos / 1e6, (allocated() - allocated) / 1e6);
            }
        }
        System.out.printf(Locale.ROOT, "held:  %8.2f MB heap after GC with one model%n",
                (heapAfterGc() - baseline) / 1e6);

        final Prediction engine = model;
        Vocabulary vocabulary = vocabulary();
        // Warm the JIT on the same shapes that are measured below.
        for (int i = 0; i < 300; i++) replay(engine, vocabulary, MESSAGES[i % MESSAGES.length][1]);

        System.out.println();
        System.out.println("## Per keystroke (Context.parse + suggest)");
        for (String[] message : MESSAGES) {
            Profile p = replay(engine, vocabulary, message[1]);
            System.out.printf(Locale.ROOT, "%-8s %6.2f us/key  %5d B/key  (%d characters)%n",
                    message[0], p.nanos / 1000.0 / p.runs, p.bytes / p.runs, p.runs);
        }

        System.out.println();
        System.out.println("## Short prefixes (300 learned words and two preference pairs)");
        for (String prefix : PREFIXES) {
            Prediction.Context context = Prediction.Context.parse("Ech ha grad " + prefix);
            String[] words = engine.suggest(context, false, vocabulary, Collections.emptyNavigableMap());
            Profile p = repeat(2_000, () -> engine.suggest(context, false, vocabulary,
                    Collections.emptyNavigableMap()));
            System.out.printf(Locale.ROOT, "%-10s %6.2f us  %5d B  -> %s%n", "'" + prefix + "'",
                    p.nanos / 1000.0 / p.runs, p.bytes / p.runs, String.join(", ", words));
        }

        System.out.println();
        System.out.println("## Replacement suggestions (tap inside an existing word)");
        for (String word : REPLACEMENTS) {
            Prediction.Context context = new Prediction.Context("de", "vo", word);
            String[] words = engine.replacements(context, vocabulary);
            Profile p = repeat(500, () -> engine.replacements(context, vocabulary));
            System.out.printf(Locale.ROOT, "%-14s %7.2f us  %6d B  -> %s%n", word,
                    p.nanos / 1000.0 / p.runs, p.bytes / p.runs, String.join(", ", words));
        }

        System.out.println();
        System.out.println("## Automatic correction probes (Space after a misspelt word)");
        for (String[] probe : CORRECTIONS) {
            Prediction.Context context = Prediction.Context.parse("Ech ha grad " + probe[0]);
            String fix = engine.correction(context, vocabulary);
            Profile p = repeat(500, () -> engine.correction(context, vocabulary));
            System.out.printf(Locale.ROOT, "%-14s %6.2f us  %5d B  -> %s (%s expected)%n", probe[0],
                    p.nanos / 1000.0 / p.runs, p.bytes / p.runs, fix, probe[1]);
        }

        System.out.println();
        System.out.println("## Dictionary operations");
        Words dictionary = new Words(Files.newInputStream(assets.resolve("words.bin")));
        List<String> probes = dictionaryProbes();
        Profile find = repeat(20_000, () -> {
            int hits = 0;
            for (String probe : probes) if (dictionary.find(probe) >= 0) hits++;
            return hits;
        });
        System.out.printf(Locale.ROOT, "find          %7.3f us/lookup  %4d B/lookup  (%d probes, %d entries)%n",
                find.nanos / 1000.0 / find.runs / probes.size(),
                find.bytes / find.runs / probes.size(), probes.size(), dictionary.size());
        for (String prefix : new String[]{"a", "s", "e", "zu", "Rechnung"}) {
            Profile scan = repeat(2_000, () -> prefixScan(dictionary, prefix));
            System.out.printf(Locale.ROOT, "scan %-12s %7.3f us  %4d B  (%d matches)%n",
                    "'" + prefix + "'", scan.nanos / 1000.0 / scan.runs, scan.bytes / scan.runs,
                    prefixScan(dictionary, prefix));
        }

        System.out.println();
        System.out.println("## Context parsing alone");
        String window = MESSAGES[0][1];
        Profile parse = repeat(100_000, () -> Prediction.Context.parse(window));
        System.out.printf(Locale.ROOT, "parse %d characters: %6.3f us  %4d B%n",
                window.length(), parse.nanos / 1000.0 / parse.runs, parse.bytes / parse.runs);
    }

    private interface Task {
        Object run() throws IOException;
    }

    private record Profile(long nanos, long bytes, int runs) {}

    /** Runs the task once unmeasured, then measures it. */
    private static Profile repeat(int runs, Task task) throws IOException {
        task.run();
        long allocated = allocated();
        long started = System.nanoTime();
        for (int i = 0; i < runs; i++) task.run();
        return new Profile(System.nanoTime() - started, allocated() - allocated, runs);
    }

    /** Types a message one character at a time, as the input service does after each key. */
    private static Profile replay(Prediction model, Vocabulary vocabulary, String message) {
        long allocated = allocated();
        long started = System.nanoTime();
        for (int i = 1; i <= message.length(); i++) {
            String window = message.substring(Math.max(0, i - 96), i);
            model.suggest(Prediction.Context.parse(window), false, vocabulary,
                    Collections.emptyNavigableMap());
        }
        return new Profile(System.nanoTime() - started, allocated() - allocated, message.length());
    }

    private static int prefixScan(Words dictionary, String prefix) {
        int index = dictionary.find(prefix);
        int i = index < 0 ? -index - 1 : index;
        int matches = 0;
        for (; i < dictionary.size() && dictionary.startsWith(i, prefix); i++) matches++;
        return matches;
    }

    private static List<String> dictionaryProbes() {
        List<String> probes = new ArrayList<>(List.of(
                "update", "ich", "the", "soorsi", "lozärn", "guet", "xyzzy"));
        for (char c = 'a'; c <= 'z'; c++) probes.add(String.valueOf(c) + c);
        return probes;
    }

    private static Vocabulary vocabulary() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (int i = 0; i < LEARNED; i++) counts.put("lernwort" + i, 3 + i % 7);
        Map<String, String> preferred = new LinkedHashMap<>();
        preferred.put("isch", "esch");
        preferred.put("nicht", "ned");
        return new Vocabulary(Collections.emptySet(), preferred, counts);
    }

    private static Prediction load(Path assets) throws IOException {
        try (InputStream index = Files.newInputStream(assets.resolve("words.bin"));
             InputStream de = Files.newInputStream(assets.resolve("german.txt"));
             InputStream en = Files.newInputStream(assets.resolve("english.txt"));
             InputStream lu = Files.newInputStream(assets.resolve("soorsi.txt"))) {
            return new Prediction(index, de, en, lu);
        }
    }

    private static long heapAfterGc() {
        Runtime runtime = Runtime.getRuntime();
        for (int i = 0; i < 4; i++) System.gc();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    /**
     * Bytes allocated by this thread so far. Zero where the JVM has no such counter, which is
     * why the script refuses a JDK older than 17.
     */
    private static long allocated() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean())
                .getCurrentThreadAllocatedBytes();
    }
}
