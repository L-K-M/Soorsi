package ch.lkm.soorsi;

import java.io.*;
import java.util.*;

/** Immutable after loading. All three vocabularies compete for the same three slots. */
final class Prediction {
    private static final int DE = 1, EN = 2, LU = 4;
    // Local speaker confirmations. These affect ranking, never automatic edits.
    private static final Set<String> CONFIRMED = new HashSet<>(Arrays.asList(
            "ech", "esch", "ned", "lozärn", "soorsi"));
    private final Words dictionary;
    private final Map<String, Seed> seeds = new LinkedHashMap<>();
    private final Map<String, Map<String, Integer>> following = new HashMap<>();

    private static final class Seed {
        final String spelling;
        int count, languages;
        Seed(String word) { spelling = word; }
    }

    Prediction(InputStream index, InputStream de, InputStream en, InputStream lu) throws IOException {
        dictionary = new Words(index);
        readPhrases(de, DE);
        readPhrases(en, EN);
        readPhrases(lu, LU);
    }

    private void readPhrases(InputStream input, int language) throws IOException {
        try (BufferedReader lines = new BufferedReader(new InputStreamReader(input, "UTF-8"))) {
            String line;
            while ((line = lines.readLine()) != null) {
                String prev = "", older = "";
                for (String word : line.trim().split(" +")) {
                    if (word.isEmpty()) continue;
                    String key = lower(word);
                    Seed seed = seeds.computeIfAbsent(key, k -> new Seed(word));
                    seed.languages |= language;
                    seed.count++;
                    if (!prev.isEmpty()) {
                        following.computeIfAbsent(prev, k -> new LinkedHashMap<>()).merge(word, 1, Integer::sum);
                    }
                    if (!older.isEmpty()) {
                        following.computeIfAbsent(older + " " + prev, k -> new LinkedHashMap<>())
                                .merge(word, 1, Integer::sum);
                    }
                    older = prev;
                    prev = key;
                }
            }
        }
    }

    static String lower(String s) {
        return s.replace('’', '\'').toLowerCase(Locale.ROOT);
    }

    record Context(String older, String previous, String prefix) {
        // Read the last two words and the word being typed in one backward pass. Splitting the whole
        // window would hand back a string for every word in it, on every keystroke.
        static Context parse(String before) {
            int word = wordStart(before, before.length());
            String prefix = before.substring(word);
            if (word == 0) return new Context("", "", prefix);
            int gap = separatorStart(before, word);
            if (gap == 0) return new Context("", "", prefix);
            int begin = wordStart(before, gap);
            String previous = lower(before.substring(begin, gap));
            if (begin == 0) return new Context("", previous, prefix);
            int earlier = separatorStart(before, begin);
            String older = earlier == 0
                    ? "" : lower(before.substring(wordStart(before, earlier), earlier));
            return new Context(older, previous, prefix);
        }

        private static boolean word(int c) {
            return Character.isLetter(c) || c == '\'' || c == '\u2019';
        }

        // Walk back over the run of letters and apostrophes that ends at end.
        private static int wordStart(String text, int end) {
            int i = end;
            while (i > 0) {
                int letter = text.codePointBefore(i);
                if (!word(letter)) break;
                i -= Character.charCount(letter);
            }
            return i;
        }

        // Walk back over the run of anything else, which separates two words.
        private static int separatorStart(String text, int end) {
            int i = end;
            while (i > 0) {
                int letter = text.codePointBefore(i);
                if (word(letter)) break;
                i -= Character.charCount(letter);
            }
            return i;
        }
    }

    static String matchCase(String word, String typed, boolean upper) {
        // "I'" is the start of "I'm", not a word in capitals.
        if (typed.chars().filter(Character::isLetter).count() > 1 && typed.equals(typed.toUpperCase(Locale.ROOT))) {
            return word.toUpperCase(Locale.ROOT);
        }
        if (typed.isEmpty() ? upper : Character.isUpperCase(typed.charAt(0))) {
            return Character.toUpperCase(word.charAt(0)) + word.substring(1);
        }
        return word;
    }

    boolean knows(String key) {
        return seeds.containsKey(key) || dictionary.find(key) >= 0;
    }

    private int language(String key) {
        Seed s = seeds.get(key);
        if (s != null) return s.languages;
        int i = dictionary.find(key);
        if (i < 0) return 0;
        return (dictionary.german(i) != 0 ? DE : 0) | (dictionary.english(i) != 0 ? EN : 0);
    }

    private static class Top {
        final String[] result = {"", "", ""};
        final int[] points = new int[3];

        void offer(String word, int score) {
            if (score <= points[2]) return;
            int i = 0;
            while (i < 3 && !result[i].equalsIgnoreCase(word)) i++;
            if (i < 3 && points[i] >= score) return;
            i = Math.min(2, i);
            while (i > 0 && points[i - 1] < score) {
                result[i] = result[i - 1];
                points[i] = points[i - 1];
                i--;
            }
            result[i] = word;
            points[i] = score;
        }
    }

    private void addFollowers(Top top, Map<String, Integer> frequencies, String prefix,
                              int base, Vocabulary personal, boolean dialect, int last, int prior) {
        for (Map.Entry<String, Integer> option : frequencies.entrySet()) {
            String key = lower(option.getKey());
            String preferred = personal.preferred().get(key);
            int language = language(key);
            int score = base + Math.min(80, option.getValue() * 5);
            // Keep a German sentence German and a dialect one dialect, as the completions do.
            if ((last & language) != 0) score += 28;
            if ((prior & language) != 0) score += 12;
            if (preferred != null && lower(preferred).startsWith(prefix)) top.offer(preferred, score + 120);
            if (key.startsWith(prefix)) {
                if (dialect && CONFIRMED.contains(key)) score += 34;
                top.offer(option.getKey(), score + personal.weight(key));
            }
        }
    }

    String[] suggest(Context text, boolean upper, Set<String> personal) {
        return suggest(text, upper, new Vocabulary(personal, Collections.emptyMap(), Collections.emptyMap()));
    }

    String[] suggest(Context text, boolean upper, Vocabulary personal) {
        String typed = text.prefix, prefix = lower(typed);
        Top top = new Top();
        if (prefix.length() > 40) return top.result;
        int last = language(text.previous);
        int prior = language(text.older);
        Map<String, Integer> pairs = following.getOrDefault(text.previous, Collections.emptyMap());
        Map<String, Integer> triples = following.getOrDefault(text.older + " " + text.previous, Collections.emptyMap());

        if (prefix.isEmpty() && text.previous.isEmpty()) {
            return new String[]{"Ech", "Ich", "I"};
        }
        // Retain phrase-specific casing (e.g. guten Morgen vs bis morgen).
        boolean dialect = last == LU || prior == LU;
        addFollowers(top, pairs, prefix, 255, personal, dialect, last, prior);
        addFollowers(top, triples, prefix, 350, personal, dialect, last, prior);
        if (!prefix.isEmpty()) {
            for (var pair : personal.preferred().entrySet()) {
                String preferred = pair.getValue();
                if (pair.getKey().equals(prefix)) {
                    // An explicit mapping wins even when three shorter targets share this prefix.
                    top.offer(preferred, 600);
                } else if (lower(preferred).startsWith(prefix)) {
                    top.offer(preferred, 520 - preferred.length());
                }
            }
            for (String word : personal.words()) {
                String key = lower(word);
                if (key.startsWith(prefix)) {
                    top.offer(word, 410 - key.length() + (key.equals(prefix) ? 80 : 0));
                }
            }
            for (String key : personal.learned().keySet()) {
                if (!key.startsWith(prefix)) continue;
                int index = dictionary.find(key);
                String display = seeds.containsKey(key) ? seeds.get(key).spelling
                        : index >= 0 ? dictionary.word(index) : key;
                top.offer(display, 198 + personal.weight(key) + (key.equals(prefix) ? 50 : 0));
            }
            for (Map.Entry<String, Seed> entry : seeds.entrySet()) {
                String key = entry.getKey();
                if (!key.startsWith(prefix)) continue;
                Seed s = entry.getValue();
                int score = (s.languages & LU) != 0 ? 153 : 149;
                score += Math.min(24, s.count * 2);
                if ((last & s.languages) != 0) score += 28;
                if ((prior & s.languages) != 0) score += 12;
                if (CONFIRMED.contains(key) && (dialect || prefix.length() >= 2)) {
                    score = Math.max(score, dialect ? 264 : 218);
                }
                if (key.equals(prefix)) score += 55;
                top.offer(s.spelling, score);
            }
            int exact = dictionary.find(prefix);
            int i = exact < 0 ? -exact - 1 : exact;
            for (; i < dictionary.size() && dictionary.startsWith(i, prefix); i++) {
                int de = dictionary.german(i), en = dictionary.english(i);
                if ((last & DE) != 0) de += 28;
                if ((last & EN) != 0) en += 28;
                int score = Math.max(de, en) + (i == exact ? 50 : 0);
                // Decode a spelling only when it can still reach the third slot.
                if (score > top.points[2]) top.offer(dictionary.word(i), score);
            }
            Top edits = corrections(text, personal);
            if (edits != null) {
                // Keep a strong literal completion first while the user is still typing.
                int ceiling = top.points[0] >= 110 ? top.points[0] - 1 : 175;
                for (int e = 0; e < 2 && !edits.result[e].isEmpty(); e++) {
                    int score = e == 0 && confident(edits, prefix.length()) ? 175 : 80 + edits.points[e] / 2;
                    // A tapped suggestion can use phrase casing. Automatic edits keep typed case.
                    String key = edits.result[e];
                    String display = follower(triples, key);
                    if (display == null) display = follower(pairs, key);
                    top.offer(display == null ? key : display, Math.min(ceiling, score));
                }
            }
        }
        for (int i = 0; i < 3; i++) {
            if (!top.result[i].isEmpty()) top.result[i] = matchCase(top.result[i], typed, upper);
        }
        return top.result;
    }

    String correction(Context text, Vocabulary personal) {
        Top edits = corrections(text, personal);
        return edits != null && confident(edits, text.prefix.length())
                ? matchCase(edits.result[0], text.prefix, false) : null;
    }

    // Relative scores, not probabilities. Short words have many coincidental neighbours.
    private static boolean confident(Top edits, int length) {
        int minimum = switch (length) {
            case 3 -> 165;
            case 4 -> 117;
            case 5 -> 108;
            case 6, 7 -> 98;
            default -> 88;
        };
        return edits.points[0] >= minimum && edits.points[0] - edits.points[1] >= 18;
    }

    // Generate a bounded set of single slips and probe the sorted index. No dictionary scan.
    private Top corrections(Context text, Vocabulary personal) {
        String typed = text.prefix, key = lower(typed);
        int length = key.length();
        if (length < 3 || length > 40 || knows(key)
                || personal.protectedSpelling(key) || !matchCase(key, typed, false).equals(typed)
                || typed.equals(typed.toUpperCase(Locale.ROOT))) return null;
        // A dialect word can take a final s (e.g. guets, eschs) even when only its stem is indexed.
        if (key.endsWith("s")) {
            Seed stem = seeds.get(key.substring(0, length - 1));
            if (stem != null && (stem.languages & LU) != 0) return null;
        }
        char[] letters = key.toCharArray();
        for (char c : letters) if (SwissKeys.neighbours(c) == null) return null;

        Top edits = new Top();
        for (int i = 0; i < length; i++) {
            char original = letters[i];
            boolean repeated = (i > 0 && letters[i - 1] == original)
                    || (i + 1 < length && letters[i + 1] == original);
            // Preserve intentional vowel length and umlauts unless the evidence is stronger.
            int penalty = (repeated ? 18 : 0) + ("äöü".indexOf(original) >= 0 ? 48 : 0);
            for (var neighbour : SwissKeys.neighbours(original)) {
                letters[i] = neighbour.letter();
                candidate(edits, text, new String(letters), -neighbour.penalty() - penalty);
            }
            letters[i] = original;
            if (i > 0 && original != letters[i - 1]) {
                letters[i] = letters[i - 1];
                letters[i - 1] = original;
                candidate(edits, text, new String(letters), 16);
                letters[i - 1] = letters[i];
                letters[i] = original;
            }
            if (length >= 5 && i > 0 && letters[i - 1] == original) {
                // A double letter is often a deliberate dialect spelling. Triples are stronger evidence.
                boolean triple = i >= 2 && letters[i - 2] == original;
                candidate(edits, text, key.substring(0, i) + key.substring(i + 1), triple ? -8 : -70);
            }
        }
        return edits;
    }

    private void candidate(Top edits, Context text, String key, int proximity) {
        Seed seed = seeds.get(key);
        int index = dictionary.find(key);
        if (index < 0 && seed == null) return;
        int de = index < 0 ? 0 : dictionary.german(index);
        int en = index < 0 ? 0 : dictionary.english(index);
        // Cap frequency so a ubiquitous word cannot overwhelm a plausible local spelling.
        int score = Math.min(155, Math.max(de, en));
        if (seed != null) score = Math.max(score, 100 + Math.min(35, seed.count * 6));
        if (de > 0 && en > 0) score += 5;
        if (follows(text.older + " " + text.previous, key)) score += 40;
        else if (follows(text.previous, key)) score += 20;
        edits.offer(key, score + proximity);
    }

    private boolean follows(String context, String key) {
        return follower(following.get(context), key) != null;
    }

    private static String follower(Map<String, Integer> options, String key) {
        if (options != null) {
            for (String word : options.keySet()) if (lower(word).equals(key)) return word;
        }
        return null;
    }
}
