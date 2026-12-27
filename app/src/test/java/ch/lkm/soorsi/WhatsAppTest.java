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

    @Test public void compressed() throws Exception {
        assertEquals(WhatsApp.read(plain(CHAT), "Alex"),
                WhatsApp.read(zip("photo.jpg", "_chat.txt", "another.jpg"), "Alex"));
        assertThrows(IOException.class, () -> WhatsApp.read(zip("a.txt", "b.txt"), null));
        assertThrows(IOException.class, () -> WhatsApp.read(zip("a.jpg"), null));
        assertThrows(IOException.class, () -> WhatsApp.read(plain("just words"), null));
        assertThrows(IOException.class, () -> WhatsApp.read(plain("PK"), null));
    }

    @Test public void inflatedLimitAppliesToNonTextToo() throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("_chat.txt"));
            zip.write(CHAT.getBytes(StandardCharsets.UTF_8));
            zip.putNextEntry(new ZipEntry("media.jpg"));
            byte[] blank = new byte[65536];
            for (int i = 0; i < 256; i++) zip.write(blank);
        }
        assertThrows(IOException.class,
                () -> WhatsApp.read(new ByteArrayInputStream(bytes.toByteArray()), "Alex"));
    }

    @Test public void largeVocabularyFinishesInsteadOfFailing() throws Exception {
        StringBuilder many = new StringBuilder("14.02.26, 19:35 - Alex: alpha\n".repeat(3));
        for (int i = 0; i < 50100; i++) many.append("14.02.26, 19:35 - Alex: w").append(letters(i)).append('\n');
        many.append("14.02.26, 19:35 - Alex: alpha\n");
        // A word that is already counted keeps counting once the vocabulary cap is reached.
        assertEquals(Map.of("alpha", 4), WhatsApp.read(plain(many.toString()), "Alex").words());
    }

    @Test public void manySendersDoNotAbortTheImport() throws Exception {
        StringBuilder chat = new StringBuilder("14.02.26, 19:35 - Alex: beta\n".repeat(3));
        for (int i = 0; i < 2100; i++) chat.append("14.02.26, 19:35 - Person").append(i).append(": alpha\n");
        var result = WhatsApp.read(plain(chat.toString()), "Alex");
        assertEquals(Map.of("beta", 3), result.words());
        assertTrue(result.senders().contains("Alex"));
        assertTrue(result.senders().size() <= 2048);
    }

    private static String letters(int value) {
        StringBuilder word = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            word.append((char) ('a' + value % 26));
            value /= 26;
        }
        return word.toString();
    }

}
