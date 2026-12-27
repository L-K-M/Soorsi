package ch.lkm.soorsi;

import static org.junit.Assert.*;
import java.io.FileInputStream;
import java.util.*;
import org.junit.BeforeClass;
import org.junit.Test;

public class PredictionTest {
    static Prediction engine;

    @BeforeClass public static void load() throws Exception {
        String base = "src/main/assets/";
        engine = new Prediction(new FileInputStream(base + "words.bin"), new FileInputStream(base + "german.txt"),
                new FileInputStream(base + "english.txt"), new FileInputStream(base + "soorsi.txt"));
    }

    private static void contains(String before, String expected) {
        List<String> words = Arrays.asList(engine.suggest(Prediction.Context.parse(before), false, Set.of()));
        assertTrue(before + " -> " + words + " missing " + expected, words.contains(expected));
        Set<String> unique = new HashSet<>();
        for (String word : words) if (!word.isEmpty()) assertTrue(words.toString(), unique.add(word));
    }

    @Test public void dialectAndCodeSwitches() {
        contains("Soo", "Soorsi");
        contains("Ech ", "ha");
        contains("Ech ha grad s ", "Update");
        contains("Chunsch hüt zobe au uf Lo", "Lozärn");
        contains("Eifach schr", "schriibe");
        contains("Can you send me the Rech", "Rechnung");
        contains("can you send me the ", "file");
        contains("Das funktioniert n", "nicht");
        contains("ich weiss es ni", "nid");
        contains("I have a qu", "question");
        contains("vielen Dank ", "für");
        contains("it’s a good ", "idea");
        assertEquals("Strasse", engine.suggest(Prediction.Context.parse("die Stras"), false, Set.of())[0]);
        contains("Guten ", "Morgen");
        contains("bis ", "morgen");
        contains("thnaks", "thanks");
        contains("keybaord", "keyboard");
    }

    @Test public void keepSpellings() {
        for (String token : List.of("ned","nid","nöd","ech","Ech","esch","isch","gsi","Soorsi","Soorsisch","TEH")) {
            assertNull(token, Prediction.correction(token, Set.of()));
        }
        assertEquals("The", Prediction.correction("Teh", Set.of()));
        assertEquals("funktioniert", Prediction.correction("funktinoiert", Set.of()));
        assertNull(Prediction.correction("teh", Set.of("Teh")));
        assertEquals("Soorsisch", engine.suggest(Prediction.Context.parse("Soor"), false, Set.of("Soorsisch"))[0]);
    }

    @Test public void voolCorrections() {
        assertEquals("cool", Prediction.correction("vool", Set.of()));
        assertEquals("Cool", Prediction.correction("Vool", Set.of()));
        for (String token : List.of("VOOL", "vOol")) {
            assertNull(token, Prediction.correction(token, Set.of()));
        }
        assertNull(Prediction.correction("vool", Set.of("Vool")));
        assertNull(Prediction.correction("vool", new Vocabulary(Set.of(), Map.of(), Map.of("vool", 4))));
        assertNull(Prediction.correction("vool", new Vocabulary(Set.of(), Map.of("vool", "cool"), Map.of())));
        assertNull(Prediction.correction("vool", new Vocabulary(Set.of(), Map.of("cool", "vool"), Map.of())));
        assertEquals("cool", engine.suggest(Prediction.Context.parse("vool"), false, Set.of())[0]);
    }

    @Test public void boundaries() {
        assertEquals("dä", Prediction.Context.parse("hallo! dä").prefix());
        assertEquals("", Prediction.Context.parse("hüt ").prefix());
        assertEquals("can't", Prediction.Context.parse("I can't").prefix());
        assertEquals("hello", Prediction.Context.parse("hello…").previous());
        assertEquals("morning", Prediction.Context.parse("good morning 🌄 ").previous());
        assertEquals("GUTEN", Prediction.matchCase("guten", "GU", false));
    }

    @Test public void confirmedAndRegionalForms() {
        for (String word : List.of("ech", "esch", "ned", "Lozärn", "Soorsi")) {
            contains("ech ha " + word.substring(0, 2), word);
        }
        contains("esch öpp", "öpper");
        contains("ech ha no öp", "öppis");
        contains("met em Schnä", "Schnäggezögli");
        contains("ich ha ", "s");
        contains("Ich habe das ", "Update");
    }

    @Test public void preferencesAndImports() {
        var profile = new Vocabulary(Set.of(), Map.of("isch", "esch"), Map.of("soorsisch", 40, "soorsislang", 4, "teh", 4));
        assertEquals("esch", engine.suggest(Prediction.Context.parse("isch"), false, profile)[0]);
        assertEquals("Esch", engine.suggest(Prediction.Context.parse("Isch"), false, profile)[0]);
        assertEquals("soorsisch", engine.suggest(Prediction.Context.parse("soorsis"), false, profile)[0]);
        assertNull(Prediction.correction("teh", profile));
        assertNull(Prediction.correction("isch", profile));
        assertEquals("the", Prediction.correction("teh", Vocabulary.EMPTY));
        assertFalse(Arrays.asList(engine.suggest(Prediction.Context.parse("soorsis"), false,
                Vocabulary.EMPTY)).contains("soorsisch"));
    }
}
