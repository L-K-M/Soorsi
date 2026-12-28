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

    @Test public void compressed() throws Exception {
        assertEquals(WhatsApp.read(plain(CHAT), "Alex"),
                WhatsApp.read(zip("photo.jpg", "_chat.txt", "another.jpg"), "Alex"));
        assertThrows(IOException.class, () -> WhatsApp.read(zip("a.txt", "b.txt"), null));
        assertThrows(IOException.class, () -> WhatsApp.read(zip("a.jpg"), null));
        assertThrows(IOException.class, () -> WhatsApp.read(plain("just words"), null));
        assertThrows(IOException.class, () -> WhatsApp.read(plain("PK"), null));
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
}
