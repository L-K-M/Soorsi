package ch.lkm.soorsi;

import static org.junit.Assert.assertEquals;
import static org.robolectric.RuntimeEnvironment.getApplication;

import java.util.Map;
import java.util.Set;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=31)
public class PreferencesTest {
    @Test public void malformedLearnedCountsDoNotHideValidWords() {
        assertMalformedCountsIgnored(Preferences.LEARNED);
    }

    @Test public void malformedLegacyImportedCountsDoNotHideValidWords() {
        assertMalformedCountsIgnored("imported");
    }

    private void assertMalformedCountsIgnored(String key) {
        var context = getApplication();
        context.getSharedPreferences("keyboard", 0).edit().putStringSet(key,
                Set.of("soorsi 3", "broken", "bad count", "negative -1", "huge 999999999999",
                        " 4")).commit();
        Preferences prefs = new Preferences(context);
        assertEquals(Map.of("soorsi", 3), prefs.learned());
        assertEquals(Map.of("soorsi", 3), prefs.vocabulary().imported());
    }
}
