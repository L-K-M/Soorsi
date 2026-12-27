package ch.lkm.soorsi;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * The sorted dictionary index, kept as one character blob.
 * Binary search folds letters in place, so nothing is copied per lookup.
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
        if (n < 0) throw new IOException("Invalid entry count");
        // Every letter takes at least one byte, so the text can never be longer than the record bytes.
        char[] text = new char[Math.max(0, data.length - 4 - 4 * n)];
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

    // InputStream.readAllBytes needs API 33 and Soorsi starts at 27.
    private static byte[] read(InputStream index) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(Math.max(16, index.available()));
        byte[] buffer = new byte[8192];
        for (int n; (n = index.read(buffer)) != -1; ) bytes.write(buffer, 0, n);
        return bytes.toByteArray();
    }

    private static int decode(byte[] data, int p, int end, char[] text, int c) throws IOException {
        while (p < end) {
            int b = data[p++] & 255;
            if (b < 0x80) {
                text[c++] = (char) b;
            } else if (b < 0xe0) {
                text[c++] = (char) ((b & 0x1f) << 6 | next(data, p++) & 0x3f);
            } else if (b < 0xf0) {
                int second = next(data, p++), third = next(data, p++);
                text[c++] = (char) ((b & 0x0f) << 12 | (second & 0x3f) << 6 | third & 0x3f);
            } else {
                int second = next(data, p++), third = next(data, p++), fourth = next(data, p++);
                int code = (b & 0x07) << 18 | (second & 0x3f) << 12 | (third & 0x3f) << 6 | fourth & 0x3f;
                text[c++] = Character.highSurrogate(code);
                text[c++] = Character.lowSurrogate(code);
            }
        }
        return c;
    }

    private static int next(byte[] data, int p) throws IOException {
        if (p >= data.length) throw new IOException("Truncated index");
        return data[p] & 255;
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
