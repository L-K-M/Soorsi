package ch.lkm.soorsi;

import static org.junit.Assert.*;

import java.util.List;
import java.util.stream.Collectors;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import ch.lkm.soorsi.Copywraith.Entry;
import ch.lkm.soorsi.Copywraith.Status;

/** The conversation with the server. SharedClipsTest covers what the keyboard makes of it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 31)
public class CopywraithTest {
    private FakeCopywraith server;

    @Before public void start() throws Exception { server = new FakeCopywraith(); }
    @After public void stop() { server.close(); }

    private List<String> texts() throws Exception {
        return server.client().list().stream().map(Entry::text).collect(Collectors.toList());
    }

    @Test public void completesTypedAddresses() {
        assertEquals("http://192.168.1.20:3742", Copywraith.address(" 192.168.1.20:3742/ "));
        assertEquals("http://nas", Copywraith.address("nas"));
        assertEquals("https://clips.example.ch", Copywraith.address("HTTPS://clips.example.ch"));
        assertEquals("https://example.ch/clips", Copywraith.address("https://example.ch/clips//"));
        assertEquals("http://[fd00::1]:3742", Copywraith.address("http://[fd00::1]:3742"));
        for (String wrong : new String[]{"", " ", "http://", "ftp://nas", "my server", "nas:port", "nas:99999",
                "http://me:secret@nas", "http://nas/?q=1", "http://nas/#a", "file:///etc"}) {
            assertNull(wrong, Copywraith.address(wrong));
        }
    }

    @Test public void checksTheAddressAndThePassword() {
        assertEquals(Status.OK, server.client().check());
        assertEquals(Status.DENIED, new Copywraith(server.url(), "wrong").check());
        server.refuse = 403;
        assertEquals(Status.NOT_SET_UP, server.client().check());
        server.refuse = 404;
        assertEquals(Status.UNKNOWN, server.client().check());
        server.refuse = 502;
        assertEquals(Status.UNREACHABLE, server.client().check());
        for (String page : new String[]{"<!doctype html><title>Router</title>", "{\"status\":\"ok\"}", "[]", "\"hi\"", ""}) {
            server.page = page;
            assertNotEquals(page, Status.OK, server.client().check());
        }
        server.close();
        assertEquals(Status.UNREACHABLE, server.client().check());
    }

    @Test public void neverFollowsARedirectWithThePassword() throws Exception {
        try (FakeCopywraith other = new FakeCopywraith()) {
            server.location = other.url() + "/api/entries";
            assertEquals(Status.UNKNOWN, server.client().check());
            assertEquals(List.of(), other.requests);
        }
    }

    @Test public void aPasswordThatNoHeaderCanCarryIsNotSent() {
        for (String password : new String[]{"", "Grüezi-2026", "line\nbreak"}) {
            assertEquals(Status.DENIED, new Copywraith(server.url(), password).check());
        }
        assertEquals(List.of(), server.requests);
    }

    @Test public void addsACopyTheWayOtherDevicesDo() throws Exception {
        Entry added = server.client().add("Grüezi \"zäme\" 😀\nÖpfel");
        assertEquals("POST /api/entries", server.requests.get(0));
        JSONObject body = server.bodies.get(0);
        assertEquals("text", body.getString("content_type"));
        assertEquals("Soorsi", body.getString("source_app"));
        assertEquals("Grüezi \"zäme\" 😀\nÖpfel", body.getJSONObject("flavors").getString("text_plain"));
        assertEquals("ID0", added.id());
        // printf 'Hoi' | shasum -a 256
        server.client().add("Hoi");
        assertEquals("3ad7b5e41acbd727c7dad49b751329efd004092fa8bd2aff41b71930ee54e81d", server.bodies.get(1).getString("content_hash"));
    }

    @Test public void listsOnlyTextsThatCanBeShown() throws Exception {
        server.put("eis", 1000);
        server.put("html", "zwöi", 2000).put("text_content", "<b>zwöi</b>");
        server.put("text", "drü", 3000).remove("flavors");
        server.put("html", "x", 4000).remove("flavors");
        server.put("image", "photo", 5000);
        server.put("file", "report.pdf", 6000);
        server.put("sk-secret", 7000).put("sensitive", true);
        server.put("  \n", 8000);
        server.put("x".repeat(Clips.MAX_LENGTH + 1), 9000);
        server.put("vier", 10_000).put("starred", true).put("new_field", new JSONObject().put("a", 1));
        assertEquals(List.of("eis", "zwöi", "drü", "vier"), texts());
        List<Entry> entries = server.client().list();
        assertEquals(List.of(false, false, false, true), entries.stream().map(Entry::starred).toList());
        // The server's clock differs from this one. Only the age of an entry counts.
        assertEquals(9000, entries.get(0).time() - entries.get(3).time(), 1000);
        assertEquals(-1000, entries.get(0).time() - android.os.SystemClock.elapsedRealtime(), 1000);
    }

    @Test public void aHugeListStillShowsTheNewestTexts() throws Exception {
        server.put("newest", 0);
        for (int i = 1; i < 12; i++) {
            server.put("html", "copy " + i, i * 1000).getJSONObject("flavors").put("text_html", "x".repeat(2 << 20));
        }
        List<String> texts = texts();
        assertEquals("newest", texts.get(0));
        assertTrue(texts.toString(), texts.size() > 4 && texts.size() < 12);
    }

    @Test public void deletingTwiceIsFine() throws Exception {
        server.put("weg", 0);
        server.client().delete("ID0");
        server.client().delete("ID0");
        assertEquals(List.of(), server.texts());
    }

    @Test public void thePasswordStaysOutOfLogs() {
        assertFalse(server.client().toString().contains(FakeCopywraith.PASSWORD));
    }
}
