package ch.lkm.soorsi;

import static org.junit.Assert.*;
import static org.robolectric.RuntimeEnvironment.getApplication;

import android.content.SharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Map;
import java.util.Set;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=31)
public class PreferencesTest {
    private static SharedPreferences store() {
        return getApplication().getSharedPreferences("keyboard", 0);
    }

    @Test public void damagedEntriesAreSkippedInsteadOfCrashing() {
        store().edit().clear()
                .putStringSet(Preferences.LEARNED, Set.of("guet 7", "kaputt x", "leer ", "minus -3", "  5"))
                .putStringSet("preferred", Set.of("isch esch", "halbloer", " leer x"))
                .commit();
        Preferences prefs = new Preferences(getApplication());
        assertEquals(Map.of("guet", 7), prefs.learned());
        assertEquals(Map.of("isch", "esch"), prefs.preferred());
        // Reading again after repair keeps working and the vocabulary builds.
        assertNotNull(prefs.vocabulary());
    }

    @Test public void healthyRoundTripUnchanged() {
        Preferences prefs = new Preferences(getApplication());
        prefs.change("Guet", true);
        prefs.prefer("isch", "esch");
        prefs.saveLearned(Map.of("soorsisch", 12));
        assertEquals(Set.of("Guet"), prefs.words());
        assertEquals(Map.of("isch", "esch"), prefs.preferred());
        assertEquals(Map.of("soorsisch", 12), prefs.learned());
    }

    @Test public void approvedCountsSurviveTheUpgradeToLearned() {
        store().edit().clear()
                .putStringSet("imported", Set.of("guet 7", "kaputt x"))
                .commit();
        Preferences prefs = new Preferences(getApplication());
        assertEquals(Map.of("guet", 7), prefs.learned());
        prefs.saveLearned(Map.of("guet", 9));
        assertTrue(store().contains(Preferences.LEARNED));
        assertFalse(store().contains("imported"));
        assertEquals(Map.of("guet", 9), prefs.learned());
    }
}
