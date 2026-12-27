package ch.lkm.soorsi;

import java.util.Collections;
import java.util.Map;
import java.util.Set;

/** One field's local preferences. Never loaded for restricted input fields. */
record Vocabulary(Set<String> words, Map<String, String> preferred, Map<String, Integer> imported) {
    static final Vocabulary EMPTY = new Vocabulary(Collections.emptySet(), Collections.emptyMap(), Collections.emptyMap());

    int weight(String key) {
        int count = imported.getOrDefault(key, 0);
        if (count == 0) return 0;
        return Math.min(70, 15 + (32 - Integer.numberOfLeadingZeros(count)) * 6);
    }

    boolean protectedSpelling(String key) {
        if (imported.containsKey(key) || preferred.containsKey(key)) return true;
        for (String word : words) if (Prediction.lower(word).equals(key)) return true;
        for (String word : preferred.values()) if (Prediction.lower(word).equals(key)) return true;
        return false;
    }
}
