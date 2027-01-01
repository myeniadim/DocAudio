package com.msku.ceng.docaudio.util;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/** Turns the bytes of a TXT file into text. Most are UTF-8; old Turkish ones are often Windows-1254. */
final class TextDecoder {

    private static final char UNREADABLE = '\uFFFD';

    private TextDecoder() { }

    static String decode(byte[] bytes) {
        if (startsWith(bytes, 0xFF, 0xFE)) return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE);
        if (startsWith(bytes, 0xFE, 0xFF)) return new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE);
        // Notes are stored by their place in the text, so what was readable as UTF-8 has to stay as it was.
        String text = new String(bytes, StandardCharsets.UTF_8);
        int unreadable = 0, special = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == UNREADABLE) unreadable++;
            else if (c > 127) special++;
        }
        // One damaged letter does not make a UTF-8 file an old one.
        return unreadable > special ? new String(bytes, Charset.forName("windows-1254")) : text;
    }

    private static boolean startsWith(byte[] bytes, int first, int second) {
        return bytes.length >= 2 && (bytes[0] & 0xFF) == first && (bytes[1] & 0xFF) == second;
    }
}
