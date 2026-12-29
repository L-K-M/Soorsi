package ch.lkm.soorsi;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Answers like the Copywraith server, over real HTTP on this computer. */
final class FakeCopywraith implements AutoCloseable {
    static final String PASSWORD = "correct horse";

    final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    final List<JSONObject> bodies = Collections.synchronizedList(new ArrayList<>());
    // Newest first, like the real one.
    private final List<JSONObject> entries = new ArrayList<>();
    private final ServerSocket socket;
    private final Thread thread;
    // Its clock is a day behind this computer's and moves with the clock of the test.
    private final Instant start = Instant.now().minusSeconds(86_400);
    private Instant now() { return start.plusMillis(android.os.SystemClock.elapsedRealtime()); }
    private int next;
    volatile int refuse;
    volatile String page, location;
    volatile CountDownLatch hold;

    FakeCopywraith() throws IOException {
        socket = new ServerSocket(0, 10, InetAddress.getLoopbackAddress());
        thread = new Thread(this::serve);
        thread.setDaemon(true);
        thread.start();
    }

    String url() { return "http://127.0.0.1:" + socket.getLocalPort(); }
    Copywraith client() { return new Copywraith(url(), PASSWORD); }

    /** Puts an entry on the server as another device would. */
    synchronized JSONObject put(String type, String text, long age) {
        try {
            JSONObject flavors = new JSONObject().put("text_plain", text);
            JSONObject entry = new JSONObject().put("id", "ID" + next++).put("content_type", type)
                    .put("text_content", text).put("flavors", flavors).put("starred", false).put("sensitive", false)
                    .put("created_at", "2020-01-01T00:00:00Z")
                    .put("updated_at", now().minusMillis(age).toString().replace("Z", "+00:00"));
            entries.add(entry);
            entries.sort((a, b) -> Instant.parse(b.optString("updated_at").replace("+00:00", "Z"))
                    .compareTo(Instant.parse(a.optString("updated_at").replace("+00:00", "Z"))));
            return entry;
        } catch (JSONException e) {
            throw new AssertionError(e);
        }
    }

    JSONObject put(String text, long age) { return put("text", text, age); }

    synchronized List<String> texts() {
        List<String> texts = new ArrayList<>();
        for (JSONObject entry : entries) texts.add(entry.optString("text_content"));
        return texts;
    }

    /** Stars a text as another device would. */
    synchronized void star(String text) throws JSONException {
        for (JSONObject entry : entries) if (entry.optString("text_content").equals(text)) entry.put("starred", true);
    }

    private void serve() {
        while (!socket.isClosed()) {
            try (Socket client = socket.accept()) {
                answer(client);
            } catch (IOException | JSONException e) {
                // The client went away, or the test is over.
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void answer(Socket client) throws IOException, JSONException, InterruptedException {
        InputStream in = new BufferedInputStream(client.getInputStream());
        String request = line(in);
        Map<String, String> headers = new HashMap<>();
        for (String line = line(in); !line.isEmpty(); line = line(in)) {
            int colon = line.indexOf(':');
            headers.put(line.substring(0, colon).toLowerCase(Locale.ROOT), line.substring(colon + 1).trim());
        }
        byte[] body = in.readNBytes(Integer.parseInt(headers.getOrDefault("content-length", "0")));
        String[] parts = request.split(" ");
        requests.add(parts[0] + " " + parts[1]);
        if (body.length > 0) bodies.add(new JSONObject(new String(body, StandardCharsets.UTF_8)));
        CountDownLatch latch = hold;
        if (latch != null) latch.await();
        int code = 200;
        String answer;
        if (page != null) answer = page;
        else if (location != null) {
            code = 302;
            answer = "";
        } else if (refuse != 0 || !("Bearer " + PASSWORD).equals(headers.get("authorization"))) {
            code = refuse != 0 ? refuse : 401;
            answer = "{\"error\":\"no\"}";
        } else synchronized (this) {
            if (parts[0].equals("GET")) {
                answer = new JSONObject().put("entries", new JSONArray(entries)).put("total", entries.size())
                        .put("has_more", false).toString();
            } else if (parts[0].equals("DELETE")) {
                String id = parts[1].substring(parts[1].lastIndexOf('/') + 1);
                code = entries.removeIf(entry -> id.equals(entry.optString("id"))) ? 204 : 404;
                answer = "";
            } else {
                JSONObject sent = bodies.get(bodies.size() - 1);
                String text = sent.getJSONObject("flavors").getString("text_plain");
                JSONObject entry = null;
                for (JSONObject old : entries) if (old.optString("text_content").equals(text)) entry = old;
                code = entry == null ? 201 : 200;
                if (entry == null) entry = put(text, 0);
                entry.put("updated_at", now().toString());
                entries.remove(entry);
                entries.add(0, entry);
                if (text.startsWith("sk-")) entry.put("sensitive", true);
                answer = new JSONObject().put("created", code == 201).put("entry", entry).toString();
            }
        }
        byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
        String date = DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.ofInstant(now(), ZoneOffset.UTC));
        String head = "HTTP/1.1 " + code + " X\r\nDate: " + date + "\r\nConnection: close\r\n"
                + (location == null ? "" : "Location: " + location + "\r\n")
                + (code == 204 ? "" : "Content-Length: " + bytes.length + "\r\n") + "\r\n";
        client.getOutputStream().write(head.getBytes(StandardCharsets.UTF_8));
        client.getOutputStream().write(bytes);
        client.getOutputStream().flush();
    }

    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        for (int c = in.read(); c != '\n'; c = in.read()) {
            if (c < 0) throw new IOException("closed");
            if (c != '\r') line.write(c);
        }
        return line.toString(StandardCharsets.UTF_8);
    }

    /**
     * Nobody answers any more once this returns. On Linux a thread that still waits in accept()
     * keeps the closed socket alive for a moment and would answer one last request.
     */
    @Override public void close() {
        try {
            socket.close();
            thread.join(10_000);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
        if (thread.isAlive()) throw new AssertionError("the server is still busy with a request");
    }
}
