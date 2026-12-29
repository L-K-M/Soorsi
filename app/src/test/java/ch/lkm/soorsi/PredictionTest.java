package ch.lkm.soorsi;

import static org.junit.Assert.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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

    private static String fix(String text) { return fix(text, Vocabulary.EMPTY); }

    private static String fix(String text, Vocabulary personal) {
        return engine.correction(Prediction.Context.parse(text), personal);
    }

    private static void contains(String before, String expected) {
        List<String> words = Arrays.asList(engine.suggest(Prediction.Context.parse(before), false, Set.of()));
        assertTrue(before + " -> " + words + " missing " + expected, words.contains(expected));
        Set<String> unique = new HashSet<>();
        for (String word : words) if (!word.isEmpty()) assertTrue(words.toString(), unique.add(word));
    }

    private static Prediction samplePhrases(String phrases) throws IOException {
        return new Prediction(new ByteArrayInputStream(new byte[4]),
                InputStream.nullInputStream(), InputStream.nullInputStream(),
                new ByteArrayInputStream(phrases.getBytes(StandardCharsets.UTF_8)));
    }

    @Test public void composedAndDecomposedContextFindTheSameFollowers() throws IOException {
        Prediction sample = samplePhrases("grüezi mitenand\nhüt git brot\nmorn git obst\nmorn git obst");
        assertEquals("mitenand", sample.suggest(Prediction.Context.parse("gru\u0308ezi "), false, Set.of())[0]);
        assertEquals("brot", sample.suggest(Prediction.Context.parse("hu\u0308t git "), false, Set.of())[0]);
        assertEquals("gru\u0308", Prediction.Context.parse("hu\u0308t git gru\u0308").prefix());
    }

    @Test public void apostropheVariantsShareASlotAndKeepTheBestSpelling() throws IOException {
        Prediction sample = samplePhrases("chum d'hei\nbi d’hei\ndorf\ndort");
        String[] choices = sample.suggest(Prediction.Context.parse("bi d"), false, Set.of());
        assertEquals("d’hei", choices[0]);
        assertTrue(Arrays.toString(choices), Arrays.asList(choices).containsAll(List.of("dorf", "dort")));
        assertEquals("d'hei", sample.suggest(Prediction.Context.parse("bi d"), false, Set.of("d'hei"))[0]);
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

    @Test public void aCapitalIIsTheEnglishPronoun() {
        // English "I have" and the dialect "i de Altstadt" share one lower-case context.
        List<String> english = Arrays.asList(engine.suggest(Prediction.Context.parse("I "), false, Set.of()));
        assertEquals(english.toString(), "have", english.get(0));
        assertEquals("don't", engine.suggest(Prediction.Context.parse("I d"), false, Set.of())[0]);
        // The particle keeps its dialect followers, whether written small or after a dialect word.
        assertEquals("de", engine.suggest(Prediction.Context.parse("i "), false, Set.of())[0]);
        List<String> dialect = Arrays.asList(engine.suggest(Prediction.Context.parse("mer gönd i "), false, Set.of()));
        assertEquals(dialect.toString(), "d", dialect.get(0));
        assertTrue(dialect.toString(), dialect.contains("de"));
        // The flag survives the split-layout copy of the context.
        assertTrue(Prediction.Context.parse("I ").onLayout(true).pronoun());
        assertFalse(Prediction.Context.parse("Ich ").onLayout(true).pronoun());
    }

    @Test public void aKnownWordWithoutAlternativesIsNotOfferedBackInAnotherCase() {
        // Tapping a word asks for a better spelling. When Soorsi knows the word and has no
        // other spelling to offer, an invented capitalisation is not one.
        String[] choices = engine.replacements(
                new Prediction.Context("Ech ha grad", "s", "gschribe"), Vocabulary.EMPTY);
        assertEquals(Arrays.toString(choices), "", String.join("", choices));
        // An alternative spelling still brings its case twin along.
        assertTrue(Arrays.asList(engine.replacements(new Prediction.Context("de", "vo", "Update"),
                Vocabulary.EMPTY)).contains("update"));
    }

    @Test public void anUnknownNameCanStillBeCapitalisedByTapping() {
        // The counterpart of the guard above: a word Soorsi has never seen may be recased.
        String[] choices = engine.replacements(
                new Prediction.Context("Ech ha grad", "s", "flürrixhüüsli"), Vocabulary.EMPTY);
        assertTrue(Arrays.toString(choices), Arrays.asList(choices).contains("Flürrixhüüsli"));
    }

    @Test public void nextWordsKeepTheLanguageOfTheSentence() {
        List<String> german = Arrays.asList(engine.suggest(Prediction.Context.parse("Ich habe das "), false, Set.of()));
        assertTrue(german.toString(), german.contains("ist"));
        assertFalse(german.toString(), german.contains("goht"));
        List<String> question = Arrays.asList(engine.suggest(Prediction.Context.parse("kannst du "), false, Set.of()));
        assertTrue(question.toString(), question.contains("nach"));
        assertFalse(question.toString(), question.contains("besch"));
        List<String> dialect = Arrays.asList(engine.suggest(Prediction.Context.parse("Ech ha das "), false, Set.of()));
        assertTrue(dialect.toString(), dialect.contains("ned"));
        assertTrue(dialect.toString(), dialect.contains("esch"));
    }

    @Test public void sparsePhrasesGetLanguageSpecificContinuations() {
        Map.of("today ", "and", "Guten Morgen ", "und", "ech zzzx ", "met",
                "I need groceries ", "and", "ich zzzx ", "und", "what ", "and")
                .forEach((before, expected) -> {
                    contains(before, expected);
                    String[] words = engine.suggest(Prediction.Context.parse(before), false, Vocabulary.EMPTY);
                    for (String word : words) assertFalse(before, word.isEmpty());
                });
        contains("what ", "do");
        contains("what ", "time");
        assertEquals("And", engine.suggest(Prediction.Context.parse("today "), true, Vocabulary.EMPTY)[0]);
        assertArrayEquals(new String[]{"Ech", "Ich", "I"},
                engine.suggest(Prediction.Context.parse(""), false, Vocabulary.EMPTY));
    }

    @Test public void unmatchedSpellingCanBeSavedFromTheBar() {
        contains("Flarzzqxy", "Flarzzqxy");
        assertNull(fix("Flarzzqxy"));
    }

    @Test public void withoutTapEvidenceTwoSlipsStaySuggestions() {
        contains("wvag", "what");
        contains("Wvag", "What");
        assertNull(fix("wvag"));
        assertNull(fix("Wvag"));
    }

    @Test public void twoSubstitutionsRequireNearbyKeysAndAConfidentMatch() {
        var taps = Map.of("what", 28);
        assertEquals("What", engine.correction(Prediction.Context.parse("Wvag"), Vocabulary.EMPTY, taps));
        assertNull(engine.correction(Prediction.Context.parse("wvag"), Vocabulary.EMPTY, Map.of("what", 58)));
        assertEquals("whatever", engine.correction(Prediction.Context.parse("wvagever"),
                Vocabulary.EMPTY, Map.of("whatever", 58)));
        // Even unusually strong evidence cannot move X to O, alone or with F to D.
        for (String typed : List.of("keybxard", "keybxarf")) {
            assertNull(typed, engine.correction(Prediction.Context.parse(typed),
                    Vocabulary.EMPTY, Map.of("keyboard", 20)));
        }
        // Two equally close taps leave "test" and "trat" too close to call.
        assertNull(engine.correction(Prediction.Context.parse("trst"), Vocabulary.EMPTY,
                Map.of("test", 12, "trat", 12)));
        // A strong two-letter candidate ("doch") competes with the single slip ("dich").
        assertNull(engine.correction(Prediction.Context.parse("fich"), Vocabulary.EMPTY,
                Map.of("dich", 14, "foch", 14, "doch", 28)));
        // A near A on its own should not turn this into the much rarer "Allee".
        assertNull(engine.correction(Prediction.Context.parse("qllee"), Vocabulary.EMPTY,
                Map.of("allee", 14, "qlles", 14, "alles", 28)));
    }

    @Test public void strongTapsRespectCaseAndSavedSpellings() {
        var taps = Map.of("what", 22);
        for (String typed : List.of("wVag", "WVAG")) {
            assertNull(engine.correction(Prediction.Context.parse(typed), Vocabulary.EMPTY, taps));
        }
        for (Vocabulary profile : List.of(
                new Vocabulary(Set.of("Wvag"), Map.of(), Map.of()),
                new Vocabulary(Set.of(), Map.of("wvag", "what"), Map.of()),
                new Vocabulary(Set.of(), Map.of(), Map.of("wvag", 4)))) {
            assertNull(engine.correction(Prediction.Context.parse("wvag"), profile, taps));
        }
        assertNull(engine.correction(Prediction.Context.parse("test"), Vocabulary.EMPTY,
                Map.of("rest", 10)));
    }

    @Test public void tapAlternativesStayBoundedAndFollowOnlyTheCurrentWord() {
        var taps = new WordTaps();
        var nearby = List.of(new SwissKeys.Neighbour('a', 20), new SwissKeys.Neighbour('d', 30));
        for (int i = 0; i < 40; i++) taps.append("s", nearby);
        var options = taps.alternatives("s".repeat(40));
        assertEquals(36, options.size());
        assertTrue(options.containsKey("aa" + "s".repeat(38)));
        assertFalse(options.containsKey("aaa" + "s".repeat(37)));
        assertTrue(taps.alternatives("different").isEmpty());
        assertTrue(taps.alternatives("s".repeat(40)).isEmpty());
    }

    @Test public void proximityRespectsThePersonalVocabularyAndPhraseCase() {
        var profile = new Vocabulary(Set.of("Zarflum"), Map.of("zarxl", "Luzern"), Map.of("zarflump", 8));
        var near = new TreeMap<>(Map.of("zarfl", 12));
        var words = Arrays.asList(engine.suggest(Prediction.Context.parse("zarxl"), false, profile, near));
        assertEquals("Luzern", words.get(0));
        assertTrue(words.toString(), words.containsAll(List.of("Zarflum", "zarflump")));
        var morning = new TreeMap<>(Map.of("morgen", 12));
        assertEquals("Morgen", engine.suggest(Prediction.Context.parse("guten mprgen"), false,
                Vocabulary.EMPTY, morning)[0]);
        assertEquals("morgen", engine.suggest(Prediction.Context.parse("bis mprgen"), false,
                Vocabulary.EMPTY, morning)[0]);
    }

    @Test public void keepSpellings() {
        for (String token : List.of("ned","nid","nöd","ech","Ech","esch","isch","gsi","Soorsi","Soorsisch","guets","eschs","chunnsch","wörd","wärde","TEH")) {
            assertNull(token, fix(token));
        }
        assertEquals("The", fix("Teh"));
        assertEquals("funktioniert", fix("funktinoiert"));
        assertNull(fix("teh", new Vocabulary(Set.of("Teh"), Map.of(), Map.of())));
        assertEquals("Soorsisch", engine.suggest(Prediction.Context.parse("Soor"), false, Set.of("Soorsisch"))[0]);
    }

    @Test public void voolCorrections() {
        assertEquals("cool", fix("vool"));
        assertEquals("Cool", fix("Vool"));
        for (String token : List.of("VOOL", "vOol")) {
            assertNull(token, fix(token));
        }
        assertNull(fix("vool", new Vocabulary(Set.of("Vool"), Map.of(), Map.of())));
        assertNull(fix("vool", new Vocabulary(Set.of(), Map.of(), Map.of("vool", 4))));
        assertNull(fix("vool", new Vocabulary(Set.of(), Map.of("vool", "cool"), Map.of())));
        assertNull(fix("vool", new Vocabulary(Set.of(), Map.of("cool", "vool"), Map.of())));
        assertEquals("cool", engine.suggest(Prediction.Context.parse("vool"), false, Set.of())[0]);
    }

    @Test public void allIndexedAndLocalSpellingsAreProtected() throws Exception {
        Path assets = Path.of("src/main/assets");
        try (var data = new DataInputStream(new BufferedInputStream(Files.newInputStream(assets.resolve("words.bin"))))) {
            int n = data.readInt();
            for (int i = 0; i < n; i++) {
                data.readUnsignedShort(); // two frequency bytes
                String word = data.readUTF();
                assertNull(word, fix(word));
                assertNull(word, fix(Prediction.lower(word)));
            }
        }
        for (String filename : List.of("german.txt", "english.txt", "soorsi.txt")) {
            for (String line : Files.readAllLines(assets.resolve(filename))) {
                for (String word : line.split(" +")) {
                    assertNull(word, fix(word));
                    assertNull(word, fix(Prediction.lower(word)));
                }
            }
        }
    }

    @Test public void correctionDependsOnLoadedWordsAndSwissKeyPositions() throws Exception {
        // An isolated vocabulary proves that the engine has no built-in replacements.
        var sample = new Prediction(new ByteArrayInputStream(new byte[4]),
                new ByteArrayInputStream("zukunft".getBytes(StandardCharsets.UTF_8)),
                new ByteArrayInputStream("world".getBytes(StandardCharsets.UTF_8)),
                new ByteArrayInputStream("wprld blüemli".getBytes(StandardCharsets.UTF_8)));
        assertNull(sample.correction(Prediction.Context.parse("vool"), Vocabulary.EMPTY));
        assertNull(sample.correction(Prediction.Context.parse("wprld"), Vocabulary.EMPTY));
        assertEquals("zukunft", sample.correction(Prediction.Context.parse("tukunft"), Vocabulary.EMPTY));
        assertNull(sample.correction(Prediction.Context.parse("xukunft"), Vocabulary.EMPTY));
        assertEquals("blüemli", sample.correction(Prediction.Context.parse("blpemli"), Vocabulary.EMPTY));
    }

    @Test public void typoSuggestionsKeepPhraseCaseAndAutomaticEditsKeepTypedCase() {
        Map.of("guten mprgen", "Morgen", "bis mprgen", "morgen",
                "ich habe das updatr", "Update", "for the updatr", "update",
                "ech ha s updatr", "Update", "uf lozärb", "Lozärn",
                "das ist ein trst", "Test")
                .forEach((before, expected) -> {
                    contains(before, expected);
                    assertEquals(before, Prediction.lower(expected), fix(before));
                });
        assertEquals("Morgen", fix("bis Mprgen"));
        assertNull(fix("guten mPrgen"));
        assertNull(fix("guten MPRGEN"));
        assertNull(fix("guten morgen"));
    }

    @Test public void layoutAndContextDriveCorrections() {
        assertEquals("world", fix("wprld"));
        assertEquals("Guten", fix("Giten"));
        assertEquals("schön", fix("scjön"));
        assertEquals("chunsch", fix("chunsvh"));
        assertEquals("Soorsi", fix("Soorai"));
        assertEquals("eifach", fix("eifsch"));
        assertEquals("hello", fix("helllo"));
        assertNull(fix("trst"));
        contains("trst", "test");
        contains("trst", "trat");
        assertEquals("test", fix("das ist ein trst"));
        for (String token : List.of("adn", "völlig", "voll", "gäll", "vOol", "VOOL", "wqrld", "zzzzx", "wo", "w'prld")) {
            assertNull(token, fix(token));
        }
    }

    @Test public void suggestionsKeepTheOriginalSpanOfAccentedWords() {
        var context = Prediction.Context.parse("eins cafe\u0301");
        assertEquals("cafe\u0301", context.prefix());
        assertEquals("eins", context.previous());
        assertTrue(Arrays.asList(engine.suggest(context, false, Set.of("caféhaus"))).contains("caféhaus"));
        assertEquals("e\u0301cole", Prediction.Context.parse("e\u0301cole").prefix());
        assertEquals("a\u0308\u0301", Prediction.Context.parse("a\u0308\u0301").prefix());
        assertEquals("कि", Prediction.Context.parse("कि").prefix());
        assertEquals("café", Prediction.Context.parse("café").prefix());
        assertEquals("test", Prediction.Context.parse("test ☀\uFE0F ").previous());
        assertEquals("tag", Prediction.Context.parse("☀\uFE0Ftag").prefix());
    }

    @Test public void boundaries() {
        assertEquals("dä", Prediction.Context.parse("hallo! dä").prefix());
        assertEquals("", Prediction.Context.parse("hüt ").prefix());
        assertEquals("can't", Prediction.Context.parse("I can't").prefix());
        assertEquals("hello", Prediction.Context.parse("hello…").previous());
        assertEquals("morning", Prediction.Context.parse("good morning 🌄 ").previous());
        assertEquals("GUTEN", Prediction.matchCase("guten", "GU", false));
        assertEquals("I'm", Prediction.matchCase("I'm", "I'", false));
        assertEquals("I'M", Prediction.matchCase("I'm", "I'M", false));
        for (String word : engine.suggest(Prediction.Context.parse("I'"), false, Set.of())) {
            assertEquals("I" + Prediction.lower(word).substring(1), word);
        }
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

    @Test public void exactPreferenceBeatsShorterTargetCompletions() {
        var profile = new Vocabulary(Set.of("isch"), Map.of(
                "isch", "eschdoch", "a", "ischa", "b", "ische", "c", "ischi"), Map.of());
        for (String typed : List.of("isch", "Isch", "ISCH")) {
            assertEquals(Prediction.matchCase("eschdoch", typed, false),
                    engine.suggest(Prediction.Context.parse(typed), false, profile)[0]);
            assertNull(fix(typed, profile));
        }
        assertNull(fix("eschdoch", profile));
    }

    @Test public void umlautLessSpellingsCompleteToUmlautWords() {
        // Sursee spellings complete from un-umlauted typing and rank first.
        assertEquals("Lozärn", engine.suggest(Prediction.Context.parse("Lozarn"), false, Set.of())[0]);
        assertEquals("Lozärn", engine.suggest(Prediction.Context.parse("z Lozarn"), false, Set.of())[0]);
        assertEquals("grüezi", engine.suggest(Prediction.Context.parse("gruezi"), false, Set.of())[0]);
        assertEquals("GRÜEZI", engine.suggest(Prediction.Context.parse("GRUEZI"), false, Set.of())[0]);
        assertEquals("nüele", engine.suggest(Prediction.Context.parse("nuele"), false, Set.of())[0]);
        assertEquals("spöter", engine.suggest(Prediction.Context.parse("spoeter"), false, Set.of())[0]);
        assertEquals("öppis", engine.suggest(Prediction.Context.parse("oppis"), false, Set.of())[0]);
        contains("schon", "schön");
        // The exact spelling still leads when both exist.
        assertEquals("schon", engine.suggest(Prediction.Context.parse("schon"), false, Set.of())[0]);
        assertEquals("Lozärn", engine.suggest(Prediction.Context.parse("Lozär"), false, Set.of())[0]);
        // Phrase context follows an umlaut-less previous word.
        contains("gruezi mit", "mitenand");
        contains("gruezi ", "mitenand");
        contains("Lozarn uf ", "Soorsi");
        // Replacements inherit the folded completions.
        assertEquals("Lozärn", engine.replacements(Prediction.Context.parse("Lozarn"), Vocabulary.EMPTY)[0]);
        // Corrections and protection stay exact: umlaut-less words are still unfamiliar.
        assertNull(fix("Lozarn"));
        assertNull(fix("gruezi"));
        assertNull(fix("spoeter"));
        assertFalse(engine.knows("lozarn"));
        assertFalse(engine.knows("gruezi"));
        assertTrue(engine.knows("lozärn"));
    }

    @Test public void oneMissingOrExtraLetterCorrectsOnlyWhenConfident() {
        assertEquals("Rechnung", fix("Rechung"));
        assertEquals("rechnung", fix("rechung"));
        assertEquals("Rechnung", fix("Rechnug"));
        assertEquals("installiert", fix("instaliert"));
        assertEquals("funktioniert", fix("funcktioniert"));
        assertEquals("Funktioniert", fix("Funtioniert"));
        assertEquals("update", fix("updte"));
        assertEquals("update", fix("the updte"));
        assertEquals("chunsch", fix("chunsh"));
        // Existing slip corrections are unchanged.
        assertEquals("help", fix("helo"));
        assertEquals("hello", fix("helllo"));
        assertEquals("The", fix("Teh"));
        assertEquals("update", fix("updaet"));
        assertEquals("world", fix("wprld"));
        // Emphasis and dialect spellings stay alone: one edit away, but below the floor.
        for (String token : List.of("mercii", "soorsii", "Soorsii", "zobee", "hoii", "güet", "wvag",
                "verspoetig", "mercy", "margrit")) {
            assertNull(token, fix(token));
        }
        // A saved spelling is protected from the deep probes as well.
        assertNull(fix("Rechung", new Vocabulary(Set.of(), Map.of(), Map.of("rechung", 4))));
        assertNull(fix("Rechung", new Vocabulary(Set.of("Rechung"), Map.of(), Map.of())));
    }

    @Test public void preferencesAndImports() {
        var profile = new Vocabulary(Set.of(), Map.of("isch", "esch"), Map.of("soorsisch", 40, "soorsislang", 4, "teh", 4));
        assertEquals("esch", engine.suggest(Prediction.Context.parse("isch"), false, profile)[0]);
        assertEquals("Esch", engine.suggest(Prediction.Context.parse("Isch"), false, profile)[0]);
        assertEquals("soorsisch", engine.suggest(Prediction.Context.parse("soorsis"), false, profile)[0]);
        assertNull(fix("teh", profile));
        assertNull(fix("isch", profile));
        assertEquals("the", fix("teh", Vocabulary.EMPTY));
        assertFalse(Arrays.asList(engine.suggest(Prediction.Context.parse("soorsis"), false,
                Vocabulary.EMPTY)).contains("soorsisch"));
    }
}
