package ch.lkm.soorsi;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * The sorted dictionary index, kept as one character blob.
 * Binary search folds letters in place, so nothing is copied per lookup.
 * The stream is owned here and closed on success and on failure, as the loader this replaces did.
 */
final class Words {
    private final char[] text;
    private final int[] start;
    private final byte[] german, english;

    Words(InputStream index) throws IOException {
        byte[] data = read(index);
        if (data.length < 4) throw new IOException("Missing index header");
        int n = ((data[0] & 255) << 24) | ((data[1] & 255) << 16)
                | ((data[2] & 255) << 8) | (data[3] & 255);
        // Every record spends four header bytes before a single letter, so a count the file cannot
        // hold is damage. Reject it before anything is sized from it.
        if (n < 0 || n > (data.length - 4) / 4) throw new IOException("Invalid entry count");
        // Every letter takes at least one byte, so the text can never be longer than the record bytes.
        char[] text = new char[data.length - 4 - 4 * n];
        start = new int[n + 1];
        german = new byte[n];
        english = new byte[n];
        int p = 4, c = 0;
        for (int i = 0; i < n; i++) {
            if (p + 4 > data.length) throw new IOException("Truncated index");
            german[i] = data[p];
            english[i] = data[p + 1];
            int length = ((data[p + 2] & 255) << 8) | (data[p + 3] & 255);
            p += 4;
            if (p + length > data.length) throw new IOException("Truncated index");
            start[i] = c;
            c = decode(data, p, p + length, text, c);
            p += length;
        }
        start[n] = c;
        this.text = text;
    }

    // InputStream.readAllBytes needs API 33 and Soorsi starts at 27. The try also hands the stream
    // back to whoever opened it, which is what the DataInputStream wrapper used to do.
    private static byte[] read(InputStream index) throws IOException {
        try (InputStream stream = index) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(Math.max(16, stream.available()));
            byte[] buffer = new byte[8192];
            for (int n; (n = stream.read(buffer)) != -1; ) bytes.write(buffer, 0, n);
            return bytes.toByteArray();
        }
    }

    /**
     * Strict UTF-8 for one record, stopping at {@code end}. A sequence that runs past the record
     * is damage, never a loan from the next record; so is a stray continuation byte, an overlong
     * form, a surrogate written out as UTF-8 and anything past U+10FFFF. Four-byte sequences
     * become the UTF-16 surrogate pair, so supplementary text survives.
     */
    private static int decode(byte[] data, int p, int end, char[] text, int c) throws IOException {
        while (p < end) {
            int b = data[p++] & 255;
            if (b < 0x80) {
                text[c++] = (char) b;
                continue;
            }
            int length = b < 0xe0 ? 2 : b < 0xf0 ? 3 : 4;
            if (b < 0xc2 || length == 4 && b > 0xf4) throw damaged();
            int code = b & (0x7f >> length);
            for (int k = 1; k < length; k++) {
                if (p >= end) throw damaged();
                int following = data[p++] & 255;
                if ((following & 0xc0) != 0x80) throw damaged();
                code = (code << 6) | (following & 0x3f);
            }
            if (code < (length == 2 ? 0x80 : length == 3 ? 0x800 : 0x10000)
                    || code > 0x10ffff || code >= 0xd800 && code <= 0xdfff) throw damaged();
            if (code < 0x10000) {
                text[c++] = (char) code;
            } else {
                text[c++] = Character.highSurrogate(code);
                text[c++] = Character.lowSurrogate(code);
            }
        }
        return c;
    }

    private static IOException damaged() {
        return new IOException("Damaged index text");
    }

    int size() { return german.length; }

    int german(int i) { return german[i] & 255; }

    int english(int i) { return english[i] & 255; }

    String word(int i) { return new String(text, start[i], start[i + 1] - start[i]); }

    boolean startsWith(int i, String prefix) {
        int from = start[i], length = start[i + 1] - start[i];
        if (prefix.length() > length) return false;
        for (int k = 0; k < prefix.length(); k++) {
            if (Character.toLowerCase(text[from + k]) != Character.toLowerCase(prefix.charAt(k))) return false;
        }
        return true;
    }

    /**
     * Same result as {@code Arrays.binarySearch} on the folded spellings: the index, or
     * -(insertion point) - 1. Both sides are folded, so a mixed-case key works too.
     */
    int find(String key) {
        int low = 0, high = german.length - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int order = compare(middle, key);
            if (order < 0) low = middle + 1;
            else if (order > 0) high = middle - 1;
            else return middle;
        }
        return -(low + 1);
    }

    private int compare(int i, String key) {
        int from = start[i], length = start[i + 1] - start[i];
        int shared = Math.min(length, key.length());
        for (int k = 0; k < shared; k++) {
            char a = Character.toLowerCase(text[from + k]);
            char b = Character.toLowerCase(key.charAt(k));
            if (a != b) return a < b ? -1 : 1;
        }
        return Integer.compare(length, key.length());
    }
}
