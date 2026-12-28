package ch.lkm.soorsi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;

/** Nearby letters for the current word only. The editor still owns the actual spelling. */
final class WordTaps {
    private record Hint(int index, char letter, int cost) {}
    private final List<Hint> hints = new ArrayList<>();
    private String word = "";

    void clear() {
        hints.clear();
        word = "";
    }

    void append(String text, List<SwissKeys.Neighbour> nearby) {
        if (text.length() != 1 || !Character.isLetter(text.charAt(0)) || word.length() >= 40) {
            clear();
            return;
        }
        for (var key : nearby) hints.add(new Hint(word.length(), key.letter(), key.penalty()));
        word += text;
    }

    void backspace() {
        if (word.isEmpty()) return;
        word = word.substring(0, word.length() - 1);
        hints.removeIf(h -> h.index >= word.length());
    }

    NavigableMap<String, Integer> alternatives(String prefix) {
        // A paste, a cursor move or an editor rewriting a commit invalidates the offsets.
        if (!word.equals(prefix)) {
            clear();
            if (prefix.length() <= 40) word = prefix;
        }
        if (hints.isEmpty() || word.length() < 2) return Collections.emptyNavigableMap();
        char[] letters = Prediction.lower(word).toCharArray();
        if (letters.length != word.length()) return Collections.emptyNavigableMap();

        // Probe at most eight single changes and 28 pairs, even for a long compound.
        hints.sort(Comparator.comparingInt(Hint::cost));
        int count = Math.min(8, hints.size());
        NavigableMap<String, Integer> options = new TreeMap<>();
        for (int i = 0; i < count; i++) {
            Hint a = hints.get(i);
            char original = letters[a.index];
            letters[a.index] = a.letter;
            options.put(new String(letters), a.cost);
            if (letters.length >= 4) {
                for (int j = 0; j < i; j++) {
                    Hint b = hints.get(j);
                    if (a.index == b.index) continue;
                    char second = letters[b.index];
                    letters[b.index] = b.letter;
                    options.put(new String(letters), a.cost + b.cost);
                    letters[b.index] = second;
                }
            }
            letters[a.index] = original;
        }
        return options;
    }
}
