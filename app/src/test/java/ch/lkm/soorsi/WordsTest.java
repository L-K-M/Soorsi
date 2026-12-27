package ch.lkm.soorsi;

import static org.junit.Assert.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.BeforeClass;
import org.junit.Test;

public class WordsTest {
    private static final String ASSET = "src/main/assets/words.bin";
    private static Words index;
    private static List<String> spellings = new ArrayList<>();
    private static List<String> folded = new ArrayList<>();
    private static List<Integer> german = new ArrayList<>(), english = new ArrayList<>();

    @BeforeClass public static void load() throws Exception {
        try (DataInputStream data = new DataInputStream(new BufferedInputStream(new FileInputStream(ASSET)))) {
            int n = data.readInt();
            for (int i = 0; i < n; i++) {
                german.add(data.readUnsignedByte());
                english.add(data.readUnsignedByte());
                String word = data.readUTF();
                spellings.add(word);
                folded.add(Prediction.lower(word));
            }
        }
        try (InputStream input = new FileInputStream(ASSET)) {
            index = new Words(input);
        }
    }

    @Test public void everyEntryMatchesTheFile() {
        assertEquals(spellings.size(), index.size());
        for (int i = 0; i < index.size(); i++) {
            assertEquals("entry " + i, spellings.get(i), index.word(i));
            assertEquals("german " + i, german.get(i).intValue(), index.german(i));
            assertEquals("english " + i, english.get(i).intValue(), index.english(i));
        }
    }

    @Test public void lookupsAgreeWithABinarySearchOverTheFoldedSpellings() {
        String[] keys = {"", "a", "ab", "abc", "so", "soorsi", "Soorsi", "zzz", "zzzzzzzzzzzzzzzzzzzzzz",
                "über", "grüezi", "ä", "a'b", "0", "q", "test", "Rechnung", "rechnung"};
        for (String key : keys) {
            String search = Prediction.lower(key);
            assertEquals(key, Collections.binarySearch(folded, search), index.find(key));
        }
        for (int i = 0; i < index.size(); i += 37) {
            String search = folded.get(i);
            assertEquals(search, i, index.find(search));
            assertEquals(search, i, index.find(spellings.get(i)));
        }
    }

    @Test public void prefixTestingAgreesWithTheStringItRepresents() {
        String[] prefixes = {"a", "ab", "so", "soo", "Soorsi", "Ä", "ä", "über", "zzz", "Strasse", ""};
        for (int i = 0; i < index.size(); i += 7) {
            String word = spellings.get(i);
            for (String prefix : prefixes) {
                assertEquals(word + " startsWith " + prefix,
                        folded.get(i).startsWith(Prediction.lower(prefix)), index.startsWith(i, prefix));
            }
        }
    }

    @Test public void multiByteTextDecodesAsUtf8() throws Exception {
        Words small = new Words(records(new String[]{"Grüezi", "Ärger", "über"}, new int[]{0, 9, 3},
                new int[]{0, 1, 200}));
        assertEquals(3, small.size());
        assertEquals("Grüezi", small.word(0));
        assertEquals("Ärger", small.word(1));
        assertEquals("über", small.word(2));
        assertEquals(9, small.german(1));
        assertEquals(200, small.english(2));
    }

    @Test public void aDamagedIndexIsRejected() throws Exception {
        for (int length : new int[]{0, 1, 2, 3}) {
            try {
                new Words(new ByteArrayInputStream(new byte[length]));
                fail("accepted " + length + " bytes");
            } catch (IOException expected) {
                // A missing entry count cannot be read.
            }
        }
        // One entry that claims ten bytes but carries two.
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream data = new DataOutputStream(bytes);
        data.writeInt(1);
        data.writeByte(1);
        data.writeByte(2);
        data.writeShort(10);
        data.write(new byte[]{'a', 'b'});
        data.flush();
        try {
            new Words(new ByteArrayInputStream(bytes.toByteArray()));
            fail("accepted a truncated spelling");
        } catch (IOException expected) {
            // Reported as a damaged index, never as a short word.
        }
    }

    private static InputStream records(String[] words, int[] german, int[] english) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream data = new DataOutputStream(bytes);
        data.writeInt(words.length);
        for (int i = 0; i < words.length; i++) {
            byte[] text = words[i].getBytes(StandardCharsets.UTF_8);
            data.writeByte(german[i]);
            data.writeByte(english[i]);
            data.writeShort(text.length);
            data.write(text);
        }
        data.flush();
        return new ByteArrayInputStream(bytes.toByteArray());
    }
}
