package ch.lkm.soorsi;

import java.util.LinkedHashMap;

/** Only repeated, individually typed words graduate to persistent vocabulary. */
final class WordLearner {
    static final int USES = 3;
    static final int MAX_LENGTH = 32;
    private static final int MAX_PENDING = 512;
    private final LinkedHashMap<String, Integer> pending = new LinkedHashMap<>(64, .75f, true);

    static boolean eligible(String word) {
        if (word.length() < 3 || word.length() > MAX_LENGTH) return false;
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            if (!Character.isLetter(c) || Character.UnicodeScript.of(c) != Character.UnicodeScript.LATIN)
                return false;
            // Allow camelCase (iPhone, eBay, MacBook): an uppercase letter after the first
            // is fine only when a lowercase letter follows it. All-caps and trailing-caps
            // words like "HELLO" or "hELLO" stay ineligible.
            if (i > 0 && Character.isUpperCase(c)) {
                boolean lowerFollows = false;
                for (int j = i + 1; j < word.length(); j++) {
                    if (Character.isLowerCase(word.charAt(j))) { lowerFollows = true; break; }
                }
                if (!lowerFollows) return false;
            }
        }
        return true;
    }

    boolean record(String word) {
        if (!eligible(word)) return false;
        String key = Prediction.lower(word);
        if (pending.merge(key, 1, Integer::sum) >= USES) {
            pending.remove(key);
            return true;
        }
        if (pending.size() > MAX_PENDING) pending.remove(pending.keySet().iterator().next());
        return false;
    }

    /** Reverse one record() call when the user undoes the word boundary. */
    void unrecord(String word) {
        if (!eligible(word)) return;
        String key = Prediction.lower(word);
        Integer count = pending.get(key);
        if (count == null) return;
        if (count <= 1) pending.remove(key);
        else pending.put(key, count - 1);
    }

    /** Whether the word has a pending (not yet graduated) learning count. */
    boolean hasPending(String word) {
        if (!eligible(word)) return false;
        return pending.containsKey(Prediction.lower(word));
    }

    boolean hasPendingWords() { return !pending.isEmpty(); }

    void clear() { pending.clear(); }
}
