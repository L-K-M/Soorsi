package ch.lkm.soorsi;

import static org.junit.Assert.*;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class DictionaryTest {
    private static final Path ASSETS = Path.of("src/main/assets");
    private static final int WORD_COUNT = 120462;
    private static final String WORDS_SHA256 = "5bbe664e565d6e8c7a6ed3877dfd87290ec8e716fc0544cc8ef21e007b7ed029";
    private static final String NOTICE_SHA256 = "33e22d31cddb62f3b63ad0594924efdee0247c17a2fbaf8f24d95162ade4be41";

    private record Entry(String word, String key, int german, int english) {}

    private static List<Entry> entries() throws IOException {
        List<Entry> result = new ArrayList<>();
        try (var data = new DataInputStream(new BufferedInputStream(Files.newInputStream(ASSETS.resolve("words.bin"))))) {
            int count = data.readInt();
            for (int i = 0; i < count; i++) {
                int german = data.readUnsignedByte();
                int english = data.readUnsignedByte();
                byte[] encoded = new byte[data.readUnsignedShort()];
                data.readFully(encoded);
                String word = new String(encoded, StandardCharsets.UTF_8);
                result.add(new Entry(word, Prediction.lower(word), german, english));
            }
            assertEquals("trailing bytes in words.bin", -1, data.read());
        }
        return result;
    }

    @Test public void shippedIndexMatchesTheReviewedReproducibleBuild() throws Exception {
        byte[] bytes = Files.readAllBytes(ASSETS.resolve("words.bin"));
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        assertEquals("run python3 tools/dictionaries.py and update this pin deliberately", WORDS_SHA256, digest);
    }

    @Test public void dictionaryNoticeMatchesTheReviewedReproducibleBuild() throws Exception {
        byte[] bytes = Files.readAllBytes(ASSETS.resolve("NOTICE.txt"));
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        assertEquals("run python3 tools/dictionaries.py and update this pin deliberately", NOTICE_SHA256, digest);
    }

    @Test public void binaryIndexIsCompleteSortedAndUnicodeAware() throws Exception {
        List<Entry> entries = entries();
        assertEquals(WORD_COUNT, entries.size());
        Set<String> keys = new HashSet<>();
        String previous = "";
        for (Entry entry : entries) {
            assertTrue(entry.word, entry.german != 0 || entry.english != 0);
            assertFalse(entry.word, entry.word.contains("ß"));
            assertTrue(entry.word, keys.add(entry.key));
            if (!previous.isEmpty()) assertTrue(previous + " !< " + entry.key, previous.compareTo(entry.key) < 0);
            previous = entry.key;
        }
        for (String word : List.of("neuchâtel", "français", "française", "façade", "fête", "château", "naïve", "côte", "rhône")) {
            assertTrue(word, keys.contains(word));
        }
        assertTrue(keys.contains("strasse"));
        assertFalse(keys.contains("straße"));
    }

    @Test public void predictionReadsLengthPrefixedUtf8RatherThanModifiedUtf() throws Exception {
        String supplementary = new String(Character.toChars(0x10400));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        byte[] encoded = supplementary.getBytes(StandardCharsets.UTF_8);
        out.writeInt(1);
        out.writeByte(1);
        out.writeByte(0);
        out.writeShort(encoded.length);
        out.write(encoded);
        out.flush();
        new Prediction(new ByteArrayInputStream(bytes.toByteArray()), new ByteArrayInputStream(new byte[0]),
                new ByteArrayInputStream(new byte[0]), new ByteArrayInputStream(new byte[0]));
    }

    @Test public void phraseCollectionsUseCleanPortableText() throws Exception {
        for (String filename : List.of("german.txt", "english.txt", "soorsi.txt")) {
            String content = new String(Files.readAllBytes(ASSETS.resolve(filename)), StandardCharsets.UTF_8);
            assertTrue(filename + " ends with a newline", content.endsWith("\n"));
            assertFalse(filename + " uses CR line endings", content.contains("\r"));
            assertFalse(filename + " uses tabs", content.contains("\t"));
            assertFalse(filename + " uses ß despite the Swiss spelling rule", content.contains("ß"));
            assertFalse(filename + " mixes apostrophe styles", content.contains("’"));
            Set<String> lines = new HashSet<>();
            String[] split = content.split("\n", -1);
            for (int index = 0; index < split.length - 1; index++) {
                String line = split[index];
                assertFalse(filename + " blank line " + (index + 1), line.isEmpty());
                assertTrue(filename + " duplicate: " + line, lines.add(line));
                assertEquals(filename + " edge whitespace: " + line, line, line.trim());
                assertFalse(filename + " double space: " + line, line.contains("  "));
                for (int i = 0; i < line.length(); i++) {
                    char c = line.charAt(i);
                    assertTrue(filename + " unexpected character " + c + " in " + line,
                            c == ' ' || c == '\'' || Character.isLetter(c));
                }
            }
        }
    }
}
