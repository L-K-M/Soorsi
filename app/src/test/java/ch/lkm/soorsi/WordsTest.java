package ch.lkm.soorsi;

import static org.junit.Assert.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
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
                // Length-prefixed UTF-8, as the asset is written. readUTF would expect Java's
                // modified UTF-8 and cannot decode a four-byte sequence at all.
                byte[] encoded = new byte[data.readUnsignedShort()];
                data.readFully(encoded);
                String word = new String(encoded, StandardCharsets.UTF_8);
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
        Words small = new Words(new ByteArrayInputStream(records(new String[]{"Grüezi", "Ärger", "über"},
                new int[]{0, 9, 3}, new int[]{0, 1, 200})));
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

    @Test public void fourByteUtf8DecodesToTheSameText() throws Exception {
        String gothic = new String(Character.toChars(0x10348));
        String lock = new String(Character.toChars(0x1f512));
        assertEquals(2, lock.length());
        // Sorted by the folded spelling, as the asset is: 'g', then U+10348, then U+1F512.
        Words small = new Words(new ByteArrayInputStream(records(new String[]{"Grüezi", gothic, lock},
                new int[]{1, 2, 3}, new int[]{4, 5, 6})));
        assertEquals(3, small.size());
        assertEquals("Grüezi", small.word(0));
        assertEquals(gothic, small.word(1));
        assertEquals(lock, small.word(2));
        assertEquals(3, small.german(2));
        assertEquals(6, small.english(2));
        assertTrue(small.startsWith(2, lock));
        assertFalse(small.startsWith(1, lock));
        assertEquals(1, small.find(gothic));
        assertEquals(2, small.find(lock));
        assertEquals(-1, small.find("a"));
    }

    @Test public void aSequenceThatRunsPastItsRecordIsRejected() throws Exception {
        // Record 0 claims a two-byte é but stops after the lead byte; the byte that would complete
        // it belongs to record 1. Read as data.length-bound, that byte silently becomes 'á' and the
        // rest of the file shifts by one.
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream data = new DataOutputStream(bytes);
        data.writeInt(2);
        record(data, new byte[]{(byte) 0xc3});
        record(data, new byte[]{'a'});
        data.flush();
        try {
            new Words(new ByteArrayInputStream(bytes.toByteArray()));
            fail("let a record borrow from the next one");
        } catch (IOException expected) {
            // A damaged record, not a word.
        }
    }

    @Test public void invalidUtf8IsRejected() throws Exception {
        byte[][] damaged = {
                {(byte) 0x80},                                         // a lone continuation byte
                {(byte) 0xc0, (byte) 0x80},                            // overlong NUL
                {(byte) 0xe0, (byte) 0x80, (byte) 0x80},               // overlong two-byte character
                {(byte) 0xed, (byte) 0xa0, (byte) 0x80},               // U+D800 written as UTF-8
                {(byte) 0xf4, (byte) 0x90, (byte) 0x80, (byte) 0x80},  // just past U+10FFFF
                {(byte) 0xf5, (byte) 0x80, (byte) 0x80, (byte) 0x80},  // not a UTF-8 lead byte
                {'a', (byte) 0xc3}};                                   // truncated at the record end
        for (byte[] spelling : damaged) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream data = new DataOutputStream(bytes);
            data.writeInt(1);
            record(data, spelling);
            data.flush();
            try {
                new Words(new ByteArrayInputStream(bytes.toByteArray()));
                fail("accepted " + Arrays.toString(spelling));
            } catch (IOException expected) {
                // Rejected rather than decoded into some other word.
            }
        }
    }

    @Test public void aCountTheFileCannotHoldIsRejectedBeforeAllocation() throws Exception {
        // An eight-byte file cannot hold more than one record. Both counts used to size the
        // offset table from the header, which threw before the damage could be reported.
        for (int count : new int[]{0x7fffffff, 100}) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream data = new DataOutputStream(bytes);
            data.writeInt(count);
            data.write(new byte[]{1, 2, 3, 4});
            data.flush();
            try {
                new Words(new ByteArrayInputStream(bytes.toByteArray()));
                fail("sized " + count + " entries from an eight-byte file");
            } catch (IOException expected) {
                // Reported as a damaged index.
            }
        }
    }

    @Test public void theIndexStreamIsClosedOnSuccessAndOnFailure() throws Exception {
        ClosingStream loaded = new ClosingStream(records(new String[]{"ab"}, new int[]{1}, new int[]{2}));
        assertEquals(1, new Words(loaded).size());
        assertTrue("open after a good load", loaded.closed);

        ClosingStream damaged = new ClosingStream(new byte[]{0, 0, 0, 1, 1, 2});
        try {
            new Words(damaged);
            fail("accepted a record without its header");
        } catch (IOException expected) {
            // Falls through to the ownership check.
        }
        assertTrue("open after a failed load", damaged.closed);
    }

    private static void record(DataOutputStream data, byte[] spelling) throws IOException {
        data.writeByte(0);
        data.writeByte(0);
        data.writeShort(spelling.length);
        data.write(spelling);
    }

    private static final class ClosingStream extends ByteArrayInputStream {
        boolean closed;

        ClosingStream(byte[] data) {
            super(data);
        }

        @Override public void close() throws IOException {
            closed = true;
            super.close();
        }
    }

    private static byte[] records(String[] words, int[] german, int[] english) throws IOException {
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
        return bytes.toByteArray();
    }
}
