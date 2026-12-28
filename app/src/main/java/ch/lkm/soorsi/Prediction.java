package ch.lkm.soorsi;

import java.io.*;
import java.util.*;

/** Immutable after loading. All three vocabularies compete for the same three slots. */
final class Prediction {
    private static final int DE = 1, EN = 2, LU = 4;
    private static final List<String> CONTRACTIONS = Arrays.asList("t", "s", "m", "re", "ll", "ve", "d");
    private static final String[] STARTERS = {"Ech", "Ich", "I"};
    private static final String[] EN_LINKS = {"and", "for", "in", "with", "to"};
    private static final String[] DE_LINKS = {"und", "mit", "in", "für", "ist"};
    private static final String[] LU_LINKS = {"met", "uf", "am", "no", "esch"};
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

    record Context(String older, String previous, String prefix, boolean split) {
        Context(String older, String previous, String prefix) {
            this(older, previous, prefix, false);
        }

        Context onLayout(boolean split) {
            return split ? new Context(older, previous, prefix, true) : this;
        }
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

        static boolean word(int c) {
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
        return suggest(text, upper, personal, Collections.emptyNavigableMap());
    }

    String[] suggest(Context text, boolean upper, Vocabulary personal, NavigableMap<String, Integer> alternatives) {
        String typed = text.prefix, prefix = lower(typed);
        Top top = new Top();
        if (prefix.length() > 40) return top.result;
        int last = language(text.previous);
        int prior = language(text.older);
        Map<String, Integer> pairs = following.getOrDefault(text.previous, Collections.emptyMap());
        Map<String, Integer> triples = following.getOrDefault(text.older + " " + text.previous, Collections.emptyMap());

        if (prefix.isEmpty() && text.previous.isEmpty()) {
            return STARTERS.clone();
        }
        // Retain phrase-specific casing (e.g. guten Morgen vs bis morgen).
        boolean dialect = last == LU || prior == LU;
        addFollowers(top, pairs, prefix, 255, personal, dialect, last, prior);
        addFollowers(top, triples, prefix, 350, personal, dialect, last, prior);
        if (prefix.isEmpty()) {
            for (String word : continuations(text, last, prior)) {
                if (top.points[2] > 0) break;
                String choice = personal.preferred().getOrDefault(lower(word), word);
                if (!choice.equalsIgnoreCase(text.previous)) top.offer(choice, 1);
            }
        } else {
            Top nearby = alternatives.isEmpty() ? null : new Top();
            for (var pair : personal.preferred().entrySet()) {
                String preferred = pair.getValue();
                if (pair.getKey().equals(prefix)) {
                    // An explicit mapping wins even when three shorter targets share this prefix.
                    top.offer(preferred, 600);
                } else if (lower(preferred).startsWith(prefix)) {
                    top.offer(preferred, 520 - preferred.length());
                } else if (nearby != null) {
                    offerNearby(nearby, alternatives, lower(preferred), preferred, 205);
                }
            }
            for (String word : personal.words()) {
                String key = lower(word);
                if (key.startsWith(prefix)) {
                    top.offer(word, 410 - key.length() + (key.equals(prefix) ? 80 : 0));
                } else if (nearby != null) offerNearby(nearby, alternatives, key, word, 195);
            }
            for (String key : personal.learned().keySet()) {
                if (!key.startsWith(prefix)) {
                    if (nearby != null) offerNearby(nearby, alternatives, key, key, 145 + personal.weight(key));
                    continue;
                }
                int index = dictionary.find(key);
                String display = seeds.containsKey(key) ? seeds.get(key).spelling
                        : index >= 0 ? dictionary.word(index) : key;
                top.offer(display, 198 + personal.weight(key) + (key.equals(prefix) ? 50 : 0));
            }
            for (Map.Entry<String, Seed> entry : seeds.entrySet()) {
                String key = entry.getKey();
                Seed s = entry.getValue();
                if (!key.startsWith(prefix)) {
                    if (nearby != null) {
                        int score = 140 + Math.min(24, s.count * 2) + ((last & s.languages) != 0 ? 28 : 0);
                        offerNearby(nearby, alternatives, key, s.spelling, score);
                    }
                    continue;
                }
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
            addDictionary(top, prefix, last, 0);
            // Keep a strong literal completion first while the user is still typing.
            int ceiling = top.points[0] >= 110 ? top.points[0] - 1 : Integer.MAX_VALUE;
            if (nearby != null) {
                for (var alternative : alternatives.entrySet()) {
                    addDictionary(nearby, alternative.getKey(), last, alternative.getValue());
                }
                for (int i = 0; i < 3 && nearby.points[i] > 0; i++) {
                    String word = nearby.result[i];
                    offerEdit(top, word, Math.min(ceiling, nearby.points[i]), triples, pairs);
                }
            }
            Top edits = corrections(text, personal, alternatives);
            if (edits != null) {
                for (int e = 0; e < 2 && !edits.result[e].isEmpty(); e++) {
                    int score = e == 0 && confident(edits, prefix.length()) ? 175 : 80 + edits.points[e] / 2;
                    offerEdit(top, edits.result[e], Math.min(ceiling, score), triples, pairs);
                }
            }
            if (ceiling == Integer.MAX_VALUE && top.points[0] < 130 && top.points[2] == 0) {
                addClosePhrases(top, prefix, alternatives, text.split);
            }
            // Even an unfamiliar spelling can be accepted or held to save it in My words.
            if (top.points[0] == 0 && Character.isLetter(typed.codePointAt(0))) top.offer(typed, 1);
        }
        for (int i = 0; i < 3; i++) {
            if (!top.result[i].isEmpty()) top.result[i] = matchCase(top.result[i], typed, upper);
        }
        return top.result;
    }

    // Revisiting a word is an explicit edit. Even a correctly spelled word can be
    // the wrong one. Search one edit away without relaxing automatic correction.
    String[] replacements(Context text, Vocabulary personal) {
        String typed = text.prefix, key = lower(typed);
        Top choices = new Top();
        String preferred = personal.preferred().get(key);
        if (preferred != null) choices.offer(preferred, 600);
        String[] completions = suggest(text, false, personal);
        for (int i = 0; i < completions.length; ++i) {
            String word = completions[i];
            if (!word.isEmpty() && !word.equalsIgnoreCase(typed)) {
                choices.offer(word, (knows(key) ? 100 : 240) - i * 20);
            }
        }
        // Probe dictionary keys rather than scanning the whole dictionary.
        String alphabet = SwissKeys.TOP + SwissKeys.HOME + SwissKeys.BOTTOM;
        for (int i = 0; i <= key.length(); i++) {
            String left = key.substring(0, i), right = key.substring(i);
            String rest = right.isEmpty() ? "" : right.substring(1);
            if (!right.isEmpty() && key.length() > 2) candidate(choices, text, left + rest, -24);
            if (right.length() >= 2 && right.charAt(0) != right.charAt(1)) {
                candidate(choices, text, left + right.charAt(1) + right.charAt(0) + right.substring(2), 20);
            }
            for (int j = 0; j < alphabet.length(); j++) {
                char c = alphabet.charAt(j);
                candidate(choices, text, left + c + right, -12);
                if (right.isEmpty() || right.charAt(0) == c) continue;
                int bonus = SwissKeys.adjacent(right.charAt(0), c) ? 12 : -18;
                candidate(choices, text, left + c + rest, bonus);
            }
        }
        if (choices.points[2] == 0 && key.length() >= 5) {
            String stem = key.substring(0, key.length() - 2);
            Context shorter = new Context(text.older, text.previous, stem);
            for (String word : suggest(shorter, false, personal)) {
                if (!word.isEmpty() && !word.equalsIgnoreCase(typed) && !word.equalsIgnoreCase(stem)) {
                    choices.offer(word, 1);
                }
            }
        }
        for (int i = 0; i < choices.result.length; i++) {
            String word = choices.result[i];
            if (!word.isEmpty()) choices.result[i] = matchCase(word, typed, false);
        }
        // A case twin belongs next to an alternative spelling. A word Soorsi already knows,
        // with nothing else to offer, would otherwise answer a tap with itself in other case.
        if (choices.result[2].isEmpty() && !(knows(key) && choices.result[0].isEmpty())) {
            String alternate = typed.equals(key) ? matchCase(key, "", true) : key;
            if (!alternate.equals(typed)) {
                int slot = choices.result[0].isEmpty() ? 0 : choices.result[1].isEmpty() ? 1 : 2;
                choices.result[slot] = alternate;
            }
        }
        return choices.result;
    }

    // An unfamiliar name can follow a known word. For a shared word like "ich" prefer
    // the language of its context, then the stronger dictionary entry.
    private String[] continuations(Context text, int last, int prior) {
        int language = last == 0 ? prior : last;
        if ((language & prior) != 0) language &= prior;
        if (language == 0) return STARTERS;
        if (language == LU) return LU_LINKS;
        if ((language & EN) == 0) return DE_LINKS;
        if ((language & DE) == 0) return EN_LINKS;
        int index = dictionary.find(last == 0 ? text.older : text.previous);
        return index >= 0 && dictionary.german(index) > dictionary.english(index) ? DE_LINKS : EN_LINKS;
    }

    // A second slip can land squarely on a key. When the strip has only weak matches,
    // check the small phrase vocabulary for adjacent letters even without two edge taps.
    private void addClosePhrases(Top top, String prefix, Map<String, Integer> alternatives, boolean split) {
        int length = prefix.length();
        if (length < 2) return;
        int limit = length < 4 ? 1 : 2;
        words: for (var entry : seeds.entrySet()) {
            String key = entry.getKey();
            if (key.length() < length) continue;
            int slips = 0;
            for (int i = 0; i < length; i++) {
                if (key.charAt(i) == prefix.charAt(i)) continue;
                if (++slips > limit || !SwissKeys.adjacent(prefix.charAt(i), key.charAt(i))
                        || split && !SwissKeys.sameHalf(prefix.charAt(i), key.charAt(i))) continue words;
            }
            if (slips == 0) continue;
            Seed seed = entry.getValue();
            int score = 110 + Math.min(15, seed.count) - 10 * slips;
            if (length == key.length()) score += 15;
            int boost = 0;
            if (slips == 2) {
                for (var option : alternatives.entrySet()) {
                    if (oneApart(option.getKey(), key)) boost = Math.max(boost, 34 - option.getValue());
                }
            }
            top.offer(seed.spelling, score + boost);
        }
    }

    private static boolean oneApart(String prefix, String word) {
        int different = 0;
        for (int i = 0; i < prefix.length(); i++) {
            if (word.charAt(i) != prefix.charAt(i) && ++different > 1) return false;
        }
        return different == 1;
    }

    private static void offerEdit(Top top, String word, int score,
                                  Map<String, Integer> triples, Map<String, Integer> pairs) {
        // A tapped suggestion can use phrase casing. Automatic edits keep typed case.
        String key = lower(word);
        String display = follower(triples, key);
        if (display == null) display = follower(pairs, key);
        top.offer(display == null ? word : display, score);
    }

    private static void offerNearby(Top top, NavigableMap<String, Integer> alternatives,
                                    String key, String display, int score) {
        // All variants have the same length. Only the closest preceding one can match,
        // so we needn't allocate a substring per seed or learned word on each tap.
        String prefix = alternatives.floorKey(key);
        if (prefix != null && key.startsWith(prefix)) {
            top.offer(display, score + (key.length() == prefix.length() ? 50 : 0) - alternatives.get(prefix));
        }
    }

    private void addDictionary(Top top, String prefix, int last, int cost) {
        int exact = dictionary.find(prefix);
        int i = exact < 0 ? -exact - 1 : exact;
        for (; i < dictionary.size() && dictionary.startsWith(i, prefix); i++) {
            int de = dictionary.german(i), en = dictionary.english(i);
            if ((last & DE) != 0) de += 28;
            if ((last & EN) != 0) en += 28;
            int score = Math.max(de, en) + (i == exact ? 50 : 0) - cost;
            // Decode a spelling only when it can still reach the third slot.
            if (score > top.points[2]) top.offer(dictionary.word(i), score);
        }
    }

    String correction(Context text, Vocabulary personal) {
        return correction(text, personal, Collections.emptyMap());
    }

    // A single non-letter hit can stand for a neighbouring letter. Score complete
    // words only, using the same frequency and context thresholds as letter slips.
    String nonLetterCorrection(Context context, String left, char hit, String right,
                               List<SwissKeys.Neighbour> neighbours, Vocabulary personal) {
        boolean digit = Character.isDigit(hit);
        String typed = left + hit + right;
        String key = lower(typed);
        if (typed.length() < 4 || typed.length() > 40 || knows(key) || personal.protectedSpelling(key)
                || !matchCase(key, typed, false).equals(typed)
                || typed.equals(typed.toUpperCase(Locale.ROOT))) return null;
        if (!digit && (left.isEmpty() || right.isEmpty())) return null;
        String a = lower(left), b = lower(right);
        boolean knownLeft = knows(a) || personal.protectedSpelling(a);
        boolean knownRight = knows(b) || personal.protectedSpelling(b);
        if (digit) {
            if (left.isEmpty() && knownRight || right.isEmpty() && knownLeft) return null;
        } else {
            // Preserve ordinary sentences, contractions and addresses.
            if (knownLeft && knownRight && a.length() > 1 && b.length() > 1
                    || hit == '.' && AutoSpace.domainEnding(b)
                    || hit == '\'' && CONTRACTIONS.contains(b)) return null;
        }
        Top edits = new Top();
        for (SwissKeys.Neighbour neighbour : neighbours) {
            candidate(edits, context, a + neighbour.letter() + b, -neighbour.penalty());
        }
        if (!confident(edits, typed.length())) return null;
        String best = edits.result[0];
        return !left.isEmpty() && Character.isUpperCase(left.charAt(0))
                ? matchCase(best, typed, false) : best;
    }

    String correction(Context text, Vocabulary personal, Map<String, Integer> alternatives) {
        Top edits = corrections(text, personal, alternatives);
        return edits != null && confident(edits, text.prefix.length())
                ? matchCase(edits.result[0], text.prefix, false) : null;
    }

    // Relative scores, not probabilities. Short words have many coincidental neighbours.
    private static boolean confident(Top edits, int length) {
        return edits.points[0] >= minimum(length) && edits.points[0] - edits.points[1] >= 18;
    }

    private static int minimum(int length) {
        return switch (length) {
            case 3 -> 165;
            case 4 -> 117;
            case 5 -> 108;
            case 6, 7 -> 98;
            default -> 88;
        };
    }

    // Rank the same complete words for the bar and for automatic edits. Prefix completions
    // and the bar's guesses without tap evidence never enter the two-letter search.
    private Top corrections(Context text, Vocabulary personal, Map<String, Integer> alternatives) {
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
        addTapEdits(edits, text, key, alternatives);
        for (int i = 0; i < length; i++) {
            char original = letters[i];
            int penalty = spellingPenalty(key, i);
            for (var neighbour : SwissKeys.neighbours(original)) {
                if (text.split && !SwissKeys.sameHalf(original, neighbour.letter())) continue;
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

    // Preserve intentional vowel length and umlauts unless the evidence is stronger.
    private static int spellingPenalty(String key, int i) {
        char c = key.charAt(i);
        boolean repeated = (i > 0 && key.charAt(i - 1) == c)
                || (i + 1 < key.length() && key.charAt(i + 1) == c);
        return (repeated ? 18 : 0) + ("äöü".indexOf(c) >= 0 ? 48 : 0);
    }

    private void addTapEdits(Top edits, Context text, String key, Map<String, Integer> alternatives) {
        // A tap costs 10 at a shared edge and nearly 50 at the edge of our search radius.
        // Two substitutions in four letters need two close hits. Each extra matching
        // letter allows ten more points of distance, capped at eight letters.
        int budget = 10 * Math.min(8, key.length());
        options: for (var option : alternatives.entrySet()) {
            String word = option.getKey();
            if (word.length() != key.length()) continue;
            int changes = 0, penalty = 0;
            for (int i = 0; i < key.length(); i++) {
                if (key.charAt(i) == word.charAt(i)) continue;
                if (++changes > 2 || !SwissKeys.adjacent(key.charAt(i), word.charAt(i))
                        || text.split && !SwissKeys.sameHalf(key.charAt(i), word.charAt(i))) continue options;
                penalty += spellingPenalty(key, i);
            }
            int distance = option.getValue();
            if (changes == 0) continue;
            if (changes == 2) {
                if (key.length() < 4 || distance > budget) continue;
                penalty += distance - (budget - 40);
            }
            // Compare competing spellings by average tap distance, so a candidate
            // explaining just one close hit doesn't automatically beat one explaining both.
            candidate(edits, text, word, -penalty, 50 - distance / changes);
        }
    }

    private void candidate(Top edits, Context text, String key, int proximity) {
        candidate(edits, text, key, proximity, 0);
    }

    private void candidate(Top edits, Context text, String key, int proximity, int tieBreak) {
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
        score += proximity;
        // Let tap position break ties between plausible words. Fade the bonus to
        // zero at the confidence threshold so a weak match can't win on touch alone.
        if (tieBreak > 0) score += Math.min(tieBreak, 2 * Math.max(0, score - minimum(key.length())));
        edits.offer(key, score);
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
