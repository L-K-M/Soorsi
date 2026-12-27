package ch.lkm.soorsi;

import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

/** Immutable after loading. All three vocabularies compete for the same three slots. */
final class Prediction {
    private static final int DE = 1, EN = 2, LU = 4;
    // Local speaker confirmations. These affect ranking, never automatic edits.
    private static final Set<String> CONFIRMED = new HashSet<>(Arrays.asList(
            "ech", "esch", "ned", "lozärn", "soorsi"));
    private final String[] keys, words;
    private final byte[] german, english;
    private final Map<String, Seed> seeds = new LinkedHashMap<>();
    private final Map<String, Map<String, Integer>> following = new HashMap<>();

    private static final class Seed {
        final String spelling;
        int count, languages;
        Seed(String word) { spelling = word; }
    }

    Prediction(InputStream index, InputStream de, InputStream en, InputStream lu) throws IOException {
        try (DataInputStream data = new DataInputStream(new BufferedInputStream(index))) {
            int n = data.readInt();
            words = new String[n];
            keys = new String[n];
            german = new byte[n];
            english = new byte[n];
            for (int i = 0; i < n; i++) {
                german[i] = data.readByte();
                english[i] = data.readByte();
                words[i] = data.readUTF();
                keys[i] = lower(words[i]);
            }
        }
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

    private static final Pattern BREAK = Pattern.compile("[^\\p{L}'’]+");
    record Context(String older, String previous, String prefix) {
        static Context parse(String before) {
            String[] parts = BREAK.split(before, -1);
            int last = parts.length - 1;
            return new Context(last > 1 ? lower(parts[last - 2]) : "",
                    last > 0 ? lower(parts[last - 1]) : "", parts[last]);
        }
    }

    static String matchCase(String word, String typed, boolean upper) {
        if (typed.length() > 1 && typed.equals(typed.toUpperCase(Locale.ROOT))) {
            return word.toUpperCase(Locale.ROOT);
        }
        if (typed.isEmpty() ? upper : Character.isUpperCase(typed.charAt(0))) {
            return Character.toUpperCase(word.charAt(0)) + word.substring(1);
        }
        return word;
    }

    private int language(String key) {
        Seed s = seeds.get(key);
        if (s != null) return s.languages;
        int i = Arrays.binarySearch(keys, key);
        if (i < 0) return 0;
        return (german[i] != 0 ? DE : 0) | (english[i] != 0 ? EN : 0);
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

    private static void addFollowers(Top top, Map<String, Integer> frequencies, String prefix,
                                     int base, Vocabulary personal, boolean dialect) {
        for (Map.Entry<String, Integer> option : frequencies.entrySet()) {
            String key = lower(option.getKey());
            String preferred = personal.preferred().get(key);
            int score = base + Math.min(80, option.getValue() * 5);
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
        addFollowers(top, pairs, prefix, 255, personal, dialect);
        addFollowers(top, triples, prefix, 350, personal, dialect);
        if (!prefix.isEmpty()) {
            for (var pair : personal.preferred().entrySet()) {
                String preferred = pair.getValue();
                if (pair.getKey().equals(prefix) || lower(preferred).startsWith(prefix)) {
                    top.offer(preferred, 520 - preferred.length());
                }
            }
            for (String word : personal.words()) {
                String key = lower(word);
                if (key.startsWith(prefix)) {
                    top.offer(word, 410 - key.length() + (key.equals(prefix) ? 80 : 0));
                }
            }
            for (String key : personal.imported().keySet()) {
                if (!key.startsWith(prefix)) continue;
                int index = Arrays.binarySearch(keys, key);
                String display = seeds.containsKey(key) ? seeds.get(key).spelling
                        : index >= 0 ? words[index] : key;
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
            int i = Arrays.binarySearch(keys, prefix);
            if (i < 0) i = -i - 1;
            for (; i < keys.length && keys[i].startsWith(prefix); i++) {
                int de = german[i] & 255, en = english[i] & 255;
                if ((last & DE) != 0) de += 28;
                if ((last & EN) != 0) en += 28;
                int score = Math.max(de, en) + (keys[i].equals(prefix) ? 50 : 0);
                top.offer(words[i], score);
            }
            String fix = correction(typed, personal);
            if (fix != null) top.offer(fix, 400);
            // Only propose a transposition if the typed prefix has no good match.
            if (top.result[0].isEmpty() && prefix.length() >= 4 && !seeds.containsKey(prefix) && Arrays.binarySearch(keys, prefix) < 0) {
                for (int p = 1; p < prefix.length(); p++) {
                    char[] chars = prefix.toCharArray();
                    chars[p] = prefix.charAt(p - 1);
                    chars[p - 1] = prefix.charAt(p);
                    String swapped = new String(chars);
                    int pos = Arrays.binarySearch(keys, swapped);
                    if (pos >= 0) top.offer(words[pos], 190 + Math.max(german[pos] & 255, english[pos] & 255));
                    if (seeds.containsKey(swapped)) top.offer(seeds.get(swapped).spelling, 305);
                }
            }
        }
        for (int i = 0; i < 3; i++) {
            if (!top.result[i].isEmpty()) top.result[i] = matchCase(top.result[i], typed, upper);
        }
        return top.result;
    }

    // A closed list keeps the automatic path independent from probabilistic suggestions.
    static String correction(String typed, Vocabulary personal) {
        if (personal.protectedSpelling(lower(typed))) return null;
        return correction(typed, personal.words());
    }

    static String correction(String typed, Set<String> personal) {
        String key = lower(typed);
        String corrected = switch (key) {
            case "vool" -> "cool";
            case "teh" -> "the";
            case "thsi", "tihs" -> "this";
            case "taht", "thta" -> "that";
            case "wiht", "wtih" -> "with";
            case "coudl" -> "could";
            case "woudl" -> "would";
            case "shoudl" -> "should";
            case "becuase", "beacuse" -> "because";
            case "pleaes", "pelase" -> "please";
            case "keybaord" -> "keyboard";
            case "adn" -> "and";
            case "thnaks", "thansk" -> "thanks";
            case "helllo" -> "hello";
            case "recieve" -> "receive";
            case "seperate" -> "separate";
            case "udn" -> "und";
            case "nciht", "nihct" -> "nicht";
            case "dnake", "dankr" -> "danke";
            case "bitet", "btite" -> "bitte";
            case "shcon", "scohn" -> "schon";
            case "shcön", "scöhn" -> "schön";
            case "glecih", "gelich" -> "gleich";
            case "wiedre" -> "wieder";
            case "eshc" -> "esch";
            case "chnusch", "chunshc" -> "chunsch";
            case "funktinoiert" -> "funktioniert";
            case "vileleicht", "vielleciht" -> "vielleicht";
            default -> null;
        };
        if (corrected == null || !matchCase(key, typed, false).equals(typed)
                || typed.equals(typed.toUpperCase(Locale.ROOT))) return null;
        for (String saved : personal) if (lower(saved).equals(key)) return null;
        return matchCase(corrected, typed, false);
    }
}
