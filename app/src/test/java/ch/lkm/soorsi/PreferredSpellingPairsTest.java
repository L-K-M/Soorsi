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

/** Damaged learned-word counts are covered by the word-learning tests; this guards the pairs. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=31)
public class PreferredSpellingPairsTest {
    private static SharedPreferences store() {
        return getApplication().getSharedPreferences("keyboard", 0);
    }

    @Test public void damagedPairsAreSkippedInsteadOfStored() {
        store().edit().clear()
                .putStringSet("preferred", Set.of("isch esch", "halbloer", " leer x", "leer ", "isch  "))
                .commit();
        Preferences prefs = new Preferences(getApplication());
        assertEquals(Map.of("isch", "esch"), prefs.preferred());
        assertNotNull(prefs.vocabulary());
    }

    @Test public void pairsRoundTripThroughTheSavedForm() {
        store().edit().clear().commit();
        Preferences prefs = new Preferences(getApplication());
        prefs.prefer("Isch", "esch");
        assertEquals("isch esch", store().getStringSet("preferred", Set.of()).iterator().next());
        assertEquals(Map.of("isch", "esch"), prefs.preferred());
        prefs.prefer("isch", null);
        assertTrue(prefs.preferred().isEmpty());
    }
}
