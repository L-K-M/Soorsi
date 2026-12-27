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

    static final String HEIGHT = "height_percent";
    static final String WORDS = "words", PREFERRED = "preferred", IMPORTED = "imported";
    static final int MIN_HEIGHT = 80, DEFAULT_HEIGHT = 100, MAX_HEIGHT = 130;

    int heightPercent() { return data.getInt(HEIGHT, DEFAULT_HEIGHT); }

    void setHeightPercent(int percent) {
        data.edit().putInt(HEIGHT, percent).apply();
    }

    boolean autoSpace() { return data.getBoolean("auto_space", true); }
    void setAutoSpace(boolean enabled) { data.edit().putBoolean("auto_space", enabled).apply(); }

    boolean correct() { return data.getBoolean("correct", true); }
    void setCorrect(boolean enabled) { data.edit().putBoolean("correct", enabled).apply(); }

    Set<String> words() {
        Set<String> words = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        words.addAll(data.getStringSet(WORDS, Collections.emptySet()));
        return words;
    }

    void change(String word, boolean add) {
        Set<String> values = words();
        values.remove(word);
        if (add) values.add(word);
        data.edit().putStringSet(WORDS, values).apply();
    }

    Vocabulary vocabulary() {
        return new Vocabulary(words(), preferred(), imported());
    }

    Map<String, String> preferred() {
        Map<String, String> result = new TreeMap<>();
        for (String item : data.getStringSet(PREFERRED, Collections.emptySet())) {
            String[] pair = item.split(" ", 2);
            if (pair.length == 2) result.put(pair[0], pair[1]);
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
        data.edit().putStringSet(PREFERRED, encoded).apply();
    }

    Map<String, Integer> imported() {
        Map<String, Integer> result = new TreeMap<>();
        for (String item : data.getStringSet(IMPORTED, Collections.emptySet())) {
            String[] pair = item.split(" ", 2);
            if (pair.length == 2) result.put(pair[0], Integer.parseInt(pair[1]));
        }
        return result;
    }

    void saveImported(Map<String, Integer> values) {
        Set<String> encoded = new HashSet<>();
        values.forEach((key, n) -> encoded.add(key + " " + n));
        data.edit().putStringSet(IMPORTED, encoded).apply();
    }
}
