package ch.lkm.soorsi;

import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.*;

public class WhatsAppTest {
    private static final String CHAT = """
            14.02.26, 19:34 - Messages are encrypted
            14.02.26, 19:35 - Alex: Ech ech ech ha öppis
            14.02.26, 19:36 - Alexandra: privat
            14.02.26, 19:36 - Alex: Ech ha öppis!
            privat
            14.02.26, 19:36 - Alexandra: privat
            14.02.26, 19:36 - Alex: ech ha öppis
            14.02.26, 19:37 - Alexandra: privat
            14.02.26, 19:38 - Alex: einmal einmal einmal
            """;

    private static ByteArrayInputStream plain(String chat) {
        return new ByteArrayInputStream(chat.getBytes(StandardCharsets.UTF_8));
    }

    private static InputStream zip(String... names) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (String name : names) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write(CHAT.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }

    @Test public void exactSpeakerAndDistinctMessages() throws Exception {
        var discovered = WhatsApp.read(plain(CHAT), null);
        assertEquals(Set.of("Alex", "Alexandra"), discovered.senders());
        assertTrue(discovered.words().isEmpty());
        var words = WhatsApp.read(plain(CHAT), "Alex").words();
        assertEquals(Map.of("ech", 3, "öppis", 3), words);
        assertEquals(Map.of("privat", 3), WhatsApp.read(plain(CHAT), "Alexandra").words());
        assertThrows(IOException.class, () -> WhatsApp.read(plain(CHAT), "alex"));
    }

    @Test public void iosAndUSFormats() throws Exception {
        String body = "Soorsi! 1234 https://privat.ch name@host.ch abc123\r\ncontinued\r\n";
        var text = "\ufeff\u200e[14.02.2026, 18:04:05] Me: " + body
                + "[2/14/26, 6:05:06\u202fPM] Me: " + body
                + "2/14/26, 6:06 PM - Me: " + body
                + "[14/02/26, 18:10:00] Me: <Media omitted>\n".repeat(3);
        assertEquals(Map.of("soorsi", 3), WhatsApp.read(plain(text), "Me").words());
    }

    @Test public void latinLettersAndApostrophes() throws Exception {
        String line = "14.02.26, 19:35 - Alex: Grüße, »Straße« 'Hallo' don't 3.14 hallo@host.ch\n";
        assertEquals(Map.of("grüße", 3, "straße", 3, "hallo", 3, "don't", 3),
                WhatsApp.read(plain(line.repeat(3)), "Alex").words());
        // Hyphens, digits and addresses stay out, and a word must be 3 to 32 letters.
        String other = "14.02.26, 19:35 - Alex: Zürich-Winterthur abc123 so soor\n";
        assertEquals(Map.of("soor", 3), WhatsApp.read(plain(other.repeat(3)), "Alex").words());
    }

    @Test public void malformedUtf8IsRejected() {
        byte[] valid = CHAT.getBytes(StandardCharsets.UTF_8);
        byte[] broken = new byte[valid.length + 1];
        broken[0] = (byte) 0xff;
        System.arraycopy(valid, 0, broken, 1, valid.length);
        assertThrows(IOException.class, () -> WhatsApp.read(new ByteArrayInputStream(broken), "Alex"));
    }

    @Test public void compressed() throws Exception {
        assertEquals(WhatsApp.read(plain(CHAT), "Alex"),
                WhatsApp.read(zip("photo.jpg", "_chat.txt", "another.jpg"), "Alex"));
        // Two text files in one archive: ambiguous.
        WhatsApp.ParseException ambiguous = assertThrows(WhatsApp.ParseException.class,
                () -> WhatsApp.read(zip("a.txt", "b.txt"), null));
        assertEquals(WhatsApp.ParseException.Reason.AMBIGUOUS, ambiguous.reason);
        // No text file at all: no messages found.
        WhatsApp.ParseException noText = assertThrows(WhatsApp.ParseException.class,
                () -> WhatsApp.read(zip("a.jpg"), null));
        assertEquals(WhatsApp.ParseException.Reason.NO_MESSAGES, noText.reason);
        // No recognizable messages in a plain file: no messages found.
        WhatsApp.ParseException noChat = assertThrows(WhatsApp.ParseException.class,
                () -> WhatsApp.read(plain("just words"), null));
        assertEquals(WhatsApp.ParseException.Reason.NO_MESSAGES, noChat.reason);
        assertThrows(IOException.class, () -> WhatsApp.read(plain("PK"), null));
    }

    @Test public void missingSenderIsDistinctFromNoMessages() {
        // Pass one discovers senders; pass two with an unknown sender must say so.
        WhatsApp.ParseException missing = assertThrows(WhatsApp.ParseException.class,
                () -> WhatsApp.read(plain(CHAT), "Nobody"));
        assertEquals(WhatsApp.ParseException.Reason.SENDER_MISSING, missing.reason);
        // Pass one with no recognizable messages at all is a different reason.
        WhatsApp.ParseException empty = assertThrows(WhatsApp.ParseException.class,
                () -> WhatsApp.read(plain("just words"), null));
        assertEquals(WhatsApp.ParseException.Reason.NO_MESSAGES, empty.reason);
    }

    @Test public void rawFileTooLargeHasItsOwnReason() {
        byte[] big = new byte[16 * 1024 * 1024 + 1];
        WhatsApp.ParseException tooLarge = assertThrows(WhatsApp.ParseException.class,
                () -> WhatsApp.read(new ByteArrayInputStream(big), null));
        assertEquals(WhatsApp.ParseException.Reason.FILE_TOO_LARGE, tooLarge.reason);
    }

    @Test public void inflatedZipBudgetHasItsOwnReason() throws Exception {
        // A small raw file whose decompressed text exceeds the 16 MB budget must not
        // claim the raw file is too large.
        var bytes = new java.io.ByteArrayOutputStream();
        try (var zip = new java.util.zip.ZipOutputStream(bytes)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("_chat.txt"));
            byte[] chunk = new byte[1024 * 1024];
            for (int i = 0; i < 17; i++) zip.write(chunk);
            zip.closeEntry();
        }
        WhatsApp.ParseException inflated = assertThrows(WhatsApp.ParseException.class,
                () -> WhatsApp.read(new ByteArrayInputStream(bytes.toByteArray()), null));
        assertEquals(WhatsApp.ParseException.Reason.INFLATED_TOO_LARGE, inflated.reason);
    }

    @Test public void chatNoticesAreNotLearned() throws Exception {
        String chat = "14.02.26, 19:35 - Alex: \u200eimage omitted\n".repeat(3)
                + "14.02.26, 19:35 - Alex: \u200evideo omitted\n".repeat(3)
                + "14.02.26, 19:35 - Alex: This message was deleted\n".repeat(3)
                + "14.02.26, 19:35 - Alex: Du hast diese Nachricht gelöscht\n".repeat(3)
                + "14.02.26, 19:35 - Alex: Missed voice call\n".repeat(3)
                + "14.02.26, 19:35 - Alex: <Media omitted>\n".repeat(3)
                + "14.02.26, 19:35 - Alex: eifach mal öppis\n".repeat(3);
        assertEquals(Map.of("eifach", 3, "mal", 3, "öppis", 3), WhatsApp.read(plain(chat), "Alex").words());
    }

    @Test public void groupNoticesAreNotSenders() throws Exception {
        String chat = "14.02.26, 19:35 - Alex added Bob: +41 79 123 45 67\n"
                + "14.02.26, 19:36 - Alex hat Bob hinzugefügt: +41 79 123 45 67\n"
                + "14.02.26, 19:36 - Alex Müller: grüezi mitenand\n";
        String text = chat.repeat(3);
        assertEquals(Set.of("Alex Müller"), WhatsApp.read(plain(text), null).senders());
        assertEquals(Map.of("grüezi", 3, "mitenand", 3), WhatsApp.read(plain(text), "Alex Müller").words());
    }

    @Test public void mediaBesideTheChatStillImports() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("media/photo.jpg"));
            byte[] blank = new byte[65536];
            for (int i = 0; i < WhatsApp.MEDIA_LIMIT / blank.length; i++) zip.write(blank);
            zip.putNextEntry(new ZipEntry("_chat.txt"));
            zip.write(CHAT.getBytes(StandardCharsets.UTF_8));
        }
        var words = WhatsApp.read(new ByteArrayInputStream(bytes.toByteArray()), "Alex").words();
        assertEquals(Map.of("ech", 3, "öppis", 3), words);
    }

    @Test public void mediaBeyondItsBudgetFailsTheImport() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("media/photo.jpg"));
            byte[] blank = new byte[65536];
            for (int i = 0; i <= WhatsApp.MEDIA_LIMIT / blank.length; i++) zip.write(blank);
            zip.putNextEntry(new ZipEntry("_chat.txt"));
            zip.write(CHAT.getBytes(StandardCharsets.UTF_8));
        }
        assertThrows(IOException.class,
                () -> WhatsApp.read(new ByteArrayInputStream(bytes.toByteArray()), "Alex"));
    }

    @Test public void largeVocabularyFinishesInsteadOfFailing() throws Exception {
        StringBuilder many = new StringBuilder("14.02.26, 19:35 - Alex: alpha\n".repeat(3));
        for (int i = 0; i < 50100; i++) many.append("14.02.26, 19:35 - Alex: w").append(letters(i)).append('\n');
        many.append("14.02.26, 19:35 - Alex: alpha\n");
        // A word that is already counted keeps counting once the vocabulary cap is reached.
        var result = WhatsApp.read(plain(many.toString()), "Alex");
        assertTrue(result.truncated());
        assertEquals(Map.of("alpha", 4), result.words());
    }

    @Test public void manySendersDoNotAbortTheImport() throws Exception {
        StringBuilder chat = new StringBuilder("14.02.26, 19:35 - Alex: beta\n".repeat(3));
        for (int i = 0; i < 2100; i++) chat.append("14.02.26, 19:35 - Person").append(i).append(": alpha\n");
        var result = WhatsApp.read(plain(chat.toString()), "Alex");
        assertEquals(Map.of("beta", 3), result.words());
        assertTrue(result.senders().contains("Alex"));
        assertEquals(2048, result.senders().size());
        assertTrue(result.truncated());
    }

    private static String letters(int value) {
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            word.append((char) ('a' + value % 26));
            value /= 26;
        }
        return word.toString();
    }

    @Test public void accentedCharacters() throws Exception {
        String text = ("14.02.26, 19:35 - Alex: café façade naïve résumé\n"
                + "14.02.26, 19:36 - Alex: café façade naïve résumé\n"
                + "14.02.26, 19:37 - Alex: café façade naïve résumé\n");
        var words = WhatsApp.read(plain(text), "Alex").words();
        assertEquals(Map.of("café", 3, "façade", 3, "naïve", 3, "résumé", 3), words);
    }
}
