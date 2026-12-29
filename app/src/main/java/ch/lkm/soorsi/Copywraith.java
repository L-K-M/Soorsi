package ch.lkm.soorsi;

import android.os.SystemClock;
import android.util.JsonReader;
import android.util.JsonToken;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.json.JSONException;
import org.json.JSONObject;

/** The user's own Copywraith server. Every call waits for the network, so keep them off the main thread. */
record Copywraith(String url, String password) {
    enum Status {
        OK,
        /** No answer, or the server is in trouble. Trying again later can help. */
        UNREACHABLE,
        /** The server does not accept the password. */
        DENIED,
        /** The server has no password yet and takes no copies until it has one. */
        NOT_SET_UP,
        /** Something else answers at this address. */
        UNKNOWN,
        /** The server will never take this copy, for example because it is too long. */
        REJECTED
    }

    static final class Refused extends IOException {
        final Status status;

        Refused(Status status) {
            super(status.name());
            this.status = status;
        }
    }

    /** A text on the server. The time is on the clock of {@link SystemClock#elapsedRealtime()}. */
    record Entry(String id, String text, long time, boolean starred) {}

    // Images and files take up places in the server's list, so ask for more than the keyboard shows.
    private static final int LIST = 60;
    private static final int CONNECT_TIMEOUT = 5_000, READ_TIMEOUT = 15_000;
    // Formatted copies can be large. The newest come first, so stop reading there.
    private static final long MAX_LIST_BYTES = 16L << 20;

    static Status status(IOException e) { return e instanceof Refused refused ? refused.status : Status.UNREACHABLE; }

    /** Completes a typed address, or returns null if it cannot be one. */
    static String address(String typed) {
        String text = typed.trim();
        if (!text.contains("://")) text = "http://" + text;
        try {
            URI uri = new URI(text);
            String scheme = String.valueOf(uri.getScheme()).toLowerCase(Locale.ROOT);
            if (!scheme.equals("http") && !scheme.equals("https") || uri.getHost() == null
                    || uri.getPort() > 65535 || uri.getUserInfo() != null || uri.getQuery() != null
                    || uri.getFragment() != null) return null;
            return scheme + "://" + uri.getRawAuthority() + uri.getRawPath().replaceAll("/+$", "");
        } catch (URISyntaxException e) {
            return null;
        }
    }

    // The password travels in a header, which carries only these characters. The server has the same rule.
    private boolean sendable() {
        return !password.isEmpty() && password.chars().allMatch(c -> c >= ' ' && c <= '~');
    }

    /** Whether the server answers and accepts the password. */
    Status check() {
        try {
            read("entries?limit=1", 0);
            return Status.OK;
        } catch (IOException e) {
            return status(e);
        }
    }

    /** Adds a copy, or moves it to the top if the server has it already. */
    Entry add(String text) throws IOException {
        String body;
        try {
            // Copywraith recognizes a text by this hash on every device.
            body = new JSONObject().put("content_type", "text").put("content_hash", hash(text))
                    .put("flavors", new JSONObject().put("text_plain", text))
                    .put("source_app", "Soorsi").toString();
        } catch (JSONException e) {
            throw new Refused(Status.REJECTED);
        }
        HttpURLConnection connection = open("POST", "entries");
        try {
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json");
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(bytes.length);
            try (var out = connection.getOutputStream()) { out.write(bytes); }
            accept(connection);
            String id = null;
            boolean starred = false;
            try (JsonReader json = reader(connection.getInputStream())) {
                json.beginObject();
                while (json.hasNext()) {
                    if (!json.nextName().equals("entry")) {
                        json.skipValue();
                        continue;
                    }
                    json.beginObject();
                    while (json.hasNext()) {
                        switch (json.nextName()) {
                            case "id" -> id = json.nextString();
                            case "starred" -> starred = json.nextBoolean();
                            default -> json.skipValue();
                        }
                    }
                    json.endObject();
                }
            } catch (IOException e) {
                throw json(e);
            } catch (IllegalStateException e) {
                throw new Refused(Status.UNKNOWN);
            }
            if (id == null) throw new Refused(Status.UNKNOWN);
            return new Entry(id, text, SystemClock.elapsedRealtime(), starred);
        } finally {
            connection.disconnect();
        }
    }

    /** Deletes a copy from the server. Other devices keep theirs. */
    void delete(String id) throws IOException {
        HttpURLConnection connection = open("DELETE", "entries/" + id);
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_NOT_FOUND) accept(connection);
        } finally {
            connection.disconnect();
        }
    }

    /** The latest texts, newest first. Leaves out what the server considers a secret. */
    List<Entry> list() throws IOException { return read("entries?limit=" + LIST, Clips.MAX_LENGTH); }

    private List<Entry> read(String path, int longest) throws IOException {
        HttpURLConnection connection = open("GET", path);
        try {
            accept(connection);
            long date = connection.getDate();
            long server = date == 0 ? System.currentTimeMillis() : date, now = SystemClock.elapsedRealtime();
            List<Entry> entries = new ArrayList<>();
            boolean found = false;
            Limited input = new Limited(connection.getInputStream());
            try (JsonReader json = reader(input)) {
                json.beginObject();
                while (json.hasNext()) {
                    if (!json.nextName().equals("entries")) {
                        json.skipValue();
                        continue;
                    }
                    found = true;
                    json.beginArray();
                    while (json.hasNext()) {
                        Entry entry = entry(json, longest, server, now);
                        if (entry != null) entries.add(entry);
                    }
                    json.endArray();
                }
            } catch (IOException e) {
                if (input.left > 0) throw json(e);
            } catch (IllegalStateException e) {
                throw new Refused(Status.UNKNOWN);
            }
            if (!found) throw new Refused(Status.UNKNOWN);
            return entries;
        } finally {
            connection.disconnect();
        }
    }

    // A web page instead of an answer is another server. A broken connection is worth another try.
    private static IOException json(IOException e) {
        return e instanceof android.util.MalformedJsonException ? new Refused(Status.UNKNOWN) : e;
    }

    private static Entry entry(JsonReader json, int longest, long server, long now) throws IOException {
        String id = null, type = null, legacy = null, plain = null, updated = null;
        boolean starred = false, sensitive = false;
        json.beginObject();
        while (json.hasNext()) {
            switch (json.nextName()) {
                case "id" -> id = json.nextString();
                case "content_type" -> type = json.nextString();
                case "updated_at" -> updated = json.nextString();
                case "starred" -> starred = json.nextBoolean();
                case "sensitive" -> sensitive = json.nextBoolean();
                case "text_content" -> legacy = text(json);
                case "flavors" -> {
                    json.beginObject();
                    while (json.hasNext()) {
                        if (json.nextName().equals("text_plain")) plain = text(json);
                        else json.skipValue();
                    }
                    json.endObject();
                }
                default -> json.skipValue();
            }
        }
        json.endObject();
        // Older entries keep a plain text here. For other types the field holds their markup.
        if (plain == null && "text".equals(type)) plain = legacy;
        if (id == null || updated == null || plain == null || sensitive || plain.isBlank()
                || plain.length() > longest || "file".equals(type) || "image".equals(type)) return null;
        try {
            // The server tells its time in whole seconds, so a fresh entry can seem to come from the future.
            long age = server - OffsetDateTime.parse(updated).toInstant().toEpochMilli();
            return new Entry(id, plain, now - age, starred);
        } catch (DateTimeException e) {
            return null;
        }
    }

    private static String text(JsonReader json) throws IOException {
        if (json.peek() == JsonToken.STRING) return json.nextString();
        json.skipValue();
        return null;
    }

    private HttpURLConnection open(String method, String path) throws IOException {
        if (!sendable()) throw new Refused(Status.DENIED);
        HttpURLConnection connection = (HttpURLConnection) new URL(url + "/api/" + path).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(CONNECT_TIMEOUT);
        connection.setReadTimeout(READ_TIMEOUT);
        connection.setUseCaches(false);
        // A redirect could carry the password to another server.
        connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Authorization", "Bearer " + password);
        return connection;
    }

    private static void accept(HttpURLConnection connection) throws IOException {
        int code = connection.getResponseCode();
        if (code >= 200 && code < 300) return;
        throw new Refused(switch (code) {
            case 401 -> Status.DENIED;
            case 403 -> Status.NOT_SET_UP;
            case 400, 413, 422 -> Status.REJECTED;
            default -> code >= 500 ? Status.UNREACHABLE : Status.UNKNOWN;
        });
    }

    private static JsonReader reader(InputStream input) {
        return new JsonReader(new InputStreamReader(input, StandardCharsets.UTF_8));
    }

    private static String hash(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(Character.forDigit(b >> 4 & 15, 16)).append(Character.forDigit(b & 15, 16));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e); // Every Android version has SHA-256.
        }
    }

    // A record would print the password.
    @Override public String toString() { return url; }

    private static final class Limited extends FilterInputStream {
        long left = MAX_LIST_BYTES;

        Limited(InputStream input) { super(input); }

        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 255;
        }

        @Override public int read(byte[] buffer, int offset, int length) throws IOException {
            if (left <= 0) return -1;
            int count = super.read(buffer, offset, (int) Math.min(length, left));
            if (count > 0) left -= count;
            return count;
        }
    }
}
