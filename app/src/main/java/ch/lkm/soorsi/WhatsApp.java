package ch.lkm.soorsi;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Streaming reader for the Android and iOS plaintext export formats. */
final class WhatsApp {
    record Result(Set<String> senders, Map<String, Integer> words, boolean truncated) {}

    /** A parse failure with a stable reason, mapped by ChatImport to a specific message. */
    static final class ParseException extends IOException {
        enum Reason { FILE_TOO_LARGE, INFLATED_TOO_LARGE, AMBIGUOUS, NO_MESSAGES, SENDER_MISSING }
        final Reason reason;
        ParseException(Reason reason) {
            super(reason.name());
            this.reason = reason;
        }
    }

    private static final int LIMIT = 16 * 1024 * 1024;
    // Separate budget for the skipped media of an archive, on top of the text limit.
    static final int MEDIA_LIMIT = 8 * LIMIT;
    private static final int MAX_WORDS = 50000;
    private static final int MAX_SENDERS = 2048;
    static final int MAX_DISPLAY = 300;
    private static final Pattern MARKS = Pattern.compile("[\u200e\u200f\u202a-\u202e\u2066-\u2069\ufeff]");
    private static final Pattern HEADER = Pattern.compile(
            "^\\[?\\d{1,4}[./-]\\d{1,2}[./-]\\d{1,4},?\\s{1,4}"
            + "\\d{1,2}[:.]\\d{2}(?:[:.]\\d{2})?(?:\\s?[AP]\\.?M\\.?)?"
            + "(?:\\]\\s+|\\s+-\\s+)([^:]{1,120}):\\s", Pattern.CASE_INSENSITIVE);
    private static final Pattern SPACE = Pattern.compile("\\s+");
    // Punctuation and quotes that never belong to a word, stripped from both ends of a token.
    private static final String EDGES = ".,!?;:()«»„“”\"…'’‘‚";
    // Latin letters, including ß and accented forms, plus the apostrophes used inside words.
    private static final Pattern WORD = Pattern.compile("[\\p{IsLatin}'’]{3,32}");
    // Media placeholders such as "image omitted" carry no vocabulary of the writer.
    private static final Pattern OMITTED = Pattern.compile("[\\p{IsLatin} ]{1,24} omitted");
    // Notices WhatsApp writes as ordinary message text: deletions and unanswered calls.
    private static final Set<String> NOTICES = Set.of(
            "this message was deleted", "you deleted this message",
            "diese nachricht wurde gelöscht", "du hast diese nachricht gelöscht",
            "nachricht gelöscht", "null",
            "missed voice call", "missed video call", "verpasster anruf", "verpasster videoanruf");
    // A group notice names an action instead of a sender, such as "Alex added Bob: +41 79 4…"
    // or "Alex hat Bob hinzugefügt: +41 79 4…". Only a label with a space can be one of these.
    private static final Pattern ACTION = Pattern.compile(
            "\\b(added|removed|changed|joined|left|created|pinned|unpinned|deleted|invited|promoted|demoted|archived"
            + "|hinzugefügt|entfernt|geändert|beigetreten|verlassen|erstellt|angeheftet|gelöscht|eingeladen"
            + "|befördert|herabgestuft|archiviert)\\b");

    // Two passes: discover sender labels first. Only count an explicitly chosen sender.
    static Result read(InputStream input, String sender) throws IOException {
        WhatsApp chat = new WhatsApp(sender);
        try (BufferedInputStream stream = new BufferedInputStream(
                new Limited(input, LIMIT, ParseException.Reason.FILE_TOO_LARGE))) {
            stream.mark(2);
            boolean zip = stream.read() == 'P' && stream.read() == 'K';
            stream.reset();
            if (zip) chat.archive(stream);
            else chat.scan(stream);
        }
        if (chat.senders.isEmpty()) {
            throw new ParseException(ParseException.Reason.NO_MESSAGES);
        }
        if (sender != null && !chat.senders.contains(sender)) {
            throw new ParseException(ParseException.Reason.SENDER_MISSING);
        }
        List<Map.Entry<String, Integer>> ranked = new ArrayList<>(chat.counts.entrySet());
        ranked.sort(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()));
        Map<String, Integer> words = new LinkedHashMap<>();
        for (var entry : ranked) {
            if (entry.getValue() < 3 || words.size() >= MAX_DISPLAY) break;
            words.put(entry.getKey(), entry.getValue());
        }
        return new Result(chat.senders, words, chat.truncated);
    }

    private boolean truncated;
    private final String selected;
    private final Set<String> senders = new TreeSet<>();
    private final Map<String, Integer> counts = new HashMap<>();

    private WhatsApp(String selected) { this.selected = selected; }

    private void archive(InputStream stream) throws IOException {
        boolean found = false;
        // Media entries get their own budget, so photos and videos cannot starve
        // the text scan that follows them in the archive.
        int mediaRemaining = MEDIA_LIMIT;
        try (ZipInputStream zip = new ZipInputStream(stream)) {
            Limited contents = new Limited(zip, LIMIT, ParseException.Reason.INFLATED_TOO_LARGE);
            byte[] discard = new byte[8192];
            int entries = 0;
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                if (++entries > 256) throw new IOException("Too many entries");
                if (!entry.isDirectory() && entry.getName().toLowerCase(Locale.ROOT).endsWith(".txt")) {
                    if (found) throw new ParseException(ParseException.Reason.AMBIGUOUS);
                    found = true;
                    scan(contents);
                } else {
                    Limited media = new Limited(zip, mediaRemaining,
                            ParseException.Reason.INFLATED_TOO_LARGE);
                    while (media.read(discard) != -1) { /* skip */ }
                    mediaRemaining = media.remaining();
                }
            }
        }
    }

    private void scan(InputStream stream) throws IOException {
        Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8.newDecoder());
        char[] buf = new char[8192];
        StringBuilder line = new StringBuilder();
        for (int n; (n = reader.read(buf)) != -1; ) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
            for (int i = 0; i < n; i++) {
                char c = buf[i];
                if (c == '\n' || c == '\r') {
                    if (line.length() > 0) accept(line.toString());
                    line.setLength(0);
                } else if (line.length() < 8192) line.append(c);
            }
        }
        if (line.length() > 0) accept(line.toString());
    }

    private void accept(String line) throws IOException {
        line = MARKS.matcher(line).replaceAll("").replace('\u202f', ' ').replace('\u00a0', ' ');
        Matcher m = HEADER.matcher(line);
        if (!m.find()) return; // Skip continuations, notices and unrecognized formats.
        String sender = m.group(1).trim();
        if (sender.isEmpty() || groupNotice(sender)) return;
        if (senders.size() < MAX_SENDERS) senders.add(sender);
        else if (!senders.contains(sender)) truncated = true;
        if (!sender.equals(selected)) return;
        String body = line.substring(m.end()).trim();
        if (body.startsWith("<") || body.startsWith(">") || body.contains("attached:")
                || body.contains("angehängt") || body.contains("weggelassen") || notice(body)) return;
        Set<String> seen = new HashSet<>();
        for (String part : SPACE.split(body)) {
            if (part.length() > 48) continue;
            String word = word(part);
            if (word != null && seen.add(word)) {
                Integer count = counts.get(word);
                if (count != null) counts.put(word, count + 1);
                else if (counts.size() < MAX_WORDS) counts.put(word, 1);
                else truncated = true;
            }
        }
    }

    /** The word inside one token, folded to lower case, or null when it is no word at all. */
    private static String word(String part) {
        int start = 0, end = part.length();
        while (start < end && EDGES.indexOf(part.charAt(start)) >= 0) start++;
        while (end > start && EDGES.indexOf(part.charAt(end - 1)) >= 0) end--;
        if (end - start < 3 || end - start > 32) return null;
        String word = part.substring(start, end);
        if (!WORD.matcher(word).matches()) return null;
        for (int i = 0; i < word.length(); i++) {
            char letter = word.charAt(i);
            if (Character.toLowerCase(letter) != letter) return word.toLowerCase(Locale.ROOT);
        }
        return word;
    }

    /** Media, call and deletion placeholders that WhatsApp writes as message text. */
    private static boolean notice(String body) {
        String text = body.toLowerCase(Locale.ROOT);
        return NOTICES.contains(text) || (text.length() <= 32 && OMITTED.matcher(text).matches());
    }

    /** A notice names an action after a name, so it is not a label anyone can choose. */
    private static boolean groupNotice(String sender) {
        return sender.indexOf(' ') >= 0 && ACTION.matcher(sender).find();
    }

    private static final class Limited extends FilterInputStream {
        private int remaining;
        private final ParseException.Reason reason;

        Limited(InputStream input, int budget, ParseException.Reason reason) {
            super(input);
            remaining = budget;
            this.reason = reason;
        }

        int remaining() { return remaining; }

        @Override public int read() throws IOException {
            int b = super.read();
            if (b != -1 && --remaining < 0) throw new ParseException(reason);
            return b;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, Math.min(len, remaining + 1));
            if (n > 0 && (remaining -= n) < 0) throw new ParseException(reason);
            return n;
        }
    }
}
