package ch.lkm.soorsi;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

final class Preferences {
    private final SharedPreferences data;

    Preferences(Context context) {
        data = context.getSharedPreferences("keyboard", Context.MODE_PRIVATE);
    }

    boolean correct() { return data.getBoolean("correct", true); }
    void setCorrect(boolean enabled) { data.edit().putBoolean("correct", enabled).apply(); }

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
}
