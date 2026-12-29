package ch.lkm.soorsi;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashSet;
import java.util.TreeMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

final class Preferences {
    private final SharedPreferences data;

    Preferences(Context context) {
        data = context.getSharedPreferences("keyboard", Context.MODE_PRIVATE);
    }

    KeyTheme theme() {
        String saved = data.getString("theme", "");
        for (KeyTheme theme : KeyTheme.values()) if (theme.name().equals(saved)) return theme;
        return KeyTheme.MEMPHIS;
    }

    void setTheme(KeyTheme theme) {
        data.edit().putString("theme", theme.name()).apply();
    }

    void listen(SharedPreferences.OnSharedPreferenceChangeListener listener) {
        data.registerOnSharedPreferenceChangeListener(listener);
    }

    void stopListening(SharedPreferences.OnSharedPreferenceChangeListener listener) {
        data.unregisterOnSharedPreferenceChangeListener(listener);
    }

    enum Size {
        HEIGHT("height_percent", 80, 100, 130, 5),
        LEFT("left_spacing_dp", 0, 2, 64, 1),
        RIGHT("right_spacing_dp", 0, 2, 64, 1),
        BOTTOM("bottom_spacing_dp", 0, 4, 64, 1);

        final String key;
        final int min, defaultValue, max, step;

        Size(String key, int min, int defaultValue, int max, int step) {
            this.key = key;
            this.min = min;
            this.defaultValue = defaultValue;
            this.max = max;
            this.step = step;
        }

        int clamp(int value) {
            int bounded = Math.max(min, Math.min(value, max));
            return bounded - (bounded - min) % step;
        }
    }

    int size(Size setting) {
        return setting.clamp(data.getInt(setting.key, setting.defaultValue));
    }

    int heightPercent() { return size(Size.HEIGHT); }

    void setSize(Size setting, int value) {
        data.edit().putInt(setting.key, setting.clamp(value)).apply();
    }

    boolean autoSpace() { return data.getBoolean("auto_space", true); }
    void setAutoSpace(boolean enabled) { data.edit().putBoolean("auto_space", enabled).apply(); }

    boolean correct() { return data.getBoolean("correct", true); }
    void setCorrect(boolean enabled) { data.edit().putBoolean("correct", enabled).apply(); }

    boolean haptic() { return data.getBoolean("haptic", true); }
    void setHaptic(boolean enabled) { data.edit().putBoolean("haptic", enabled).apply(); }

    static final String CLIPBOARD = "clipboard";

    boolean clipboard() { return data.getBoolean(CLIPBOARD, true); }
    void setClipboard(boolean enabled) { data.edit().putBoolean(CLIPBOARD, enabled).apply(); }

    static final String COPYWRAITH_URL = "copywraith_url", COPYWRAITH_PASSWORD = "copywraith_password";

    /** The user's Copywraith server, or null while none is connected. */
    Copywraith copywraith() {
        String url = data.getString(COPYWRAITH_URL, null);
        return url == null ? null : new Copywraith(url, data.getString(COPYWRAITH_PASSWORD, ""));
    }

    void setCopywraith(Copywraith server) {
        SharedPreferences.Editor edit = data.edit();
        if (server == null) edit.remove(COPYWRAITH_URL).remove(COPYWRAITH_PASSWORD);
        else edit.putString(COPYWRAITH_URL, server.url()).putString(COPYWRAITH_PASSWORD, server.password());
        edit.apply();
    }

    static final String LEARNING = "learn_from_typing";
    static final String LEARNED = "learned";

    boolean learning() { return data.getBoolean(LEARNING, true); }
    void setLearning(boolean enabled) { data.edit().putBoolean(LEARNING, enabled).apply(); }

    Set<String> words() {
        Set<String> words = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        words.addAll(data.getStringSet("words", Collections.emptySet()));
        return words;
    }

    void change(String word, boolean add) {
        Set<String> values = words();
        values.remove(word);
        if (add) values.add(word);
        data.edit().putStringSet("words", values).apply();
    }

    Vocabulary vocabulary() {
        return new Vocabulary(words(), preferred(), learned());
    }

    Map<String, String> preferred() {
        Map<String, String> result = new TreeMap<>();
        for (String item : data.getStringSet("preferred", Collections.emptySet())) {
            String[] pair = item.split(" ", 2);
            if (pair.length != 2) continue;
            // A second space after the key leaves the space in the saved spelling; trim
            // repairs it and drops whitespace-only values. Valid spellings are trimmed already.
            String original = pair[0].trim(), spelling = pair[1].trim();
            if (!original.isEmpty() && !spelling.isEmpty()) result.put(original, spelling);
        }
        return result;
    }

    void prefer(String original, String spelling) {
        Map<String, String> pairs = preferred();
        String key = Prediction.lower(original);
        if (spelling == null) pairs.remove(key);
        else pairs.put(key, spelling);
        Set<String> encoded = new HashSet<>();
        pairs.forEach((from, to) -> encoded.add(from + " " + to));
        data.edit().putStringSet("preferred", encoded).apply();
    }

    Map<String, Integer> learned() {
        Map<String, Integer> result = new TreeMap<>();
        // Keep words the user already approved in older versions.
        String key = data.contains(LEARNED) ? LEARNED : "imported";
        for (String item : data.getStringSet(key, Collections.emptySet())) {
            String[] pair = item.split(" ", 2);
            if (pair.length != 2 || pair[0].isEmpty()) continue;
            try {
                int count = Integer.parseInt(pair[1]);
                if (count > 0) result.merge(pair[0], count, Math::max);
            } catch (NumberFormatException ignored) {
                // One malformed legacy count must not block keyboard startup.
            }
        }
        return result;
    }

    void saveLearned(Map<String, Integer> values) {
        Set<String> encoded = new HashSet<>();
        values.forEach((key, n) -> encoded.add(key + " " + n));
        data.edit().putStringSet(LEARNED, encoded).remove("imported").apply();
    }
}
