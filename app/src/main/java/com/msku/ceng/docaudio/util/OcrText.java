package com.msku.ceng.docaudio.util;

import java.util.List;

/** Puts recognized pieces of text together, so that a sentence is not cut where a line or a page ends. */
final class OcrText {

    private static final String SENTENCE_END = ".!?:;…\"”’»)";

    private OcrText() { }

    /** Adds a line, a block or a page. A new paragraph starts unless the sentence before clearly goes on. */
    static void append(StringBuilder text, String next, boolean sameBlock) {
        next = next.trim();
        if (next.isEmpty()) return;
        int length = text.length();
        if (length > 0) {
            char last = text.charAt(length - 1);
            boolean goesOn = Character.isLowerCase(next.charAt(0));
            if (goesOn && last == '-' && length > 1 && Character.isLetter(text.charAt(length - 2))) {
                // A word divided at the end of the line.
                text.setLength(length - 1);
            } else if (sameBlock || goesOn && SENTENCE_END.indexOf(last) < 0) {
                text.append('\n');
            } else {
                text.append("\n\n");
            }
        }
        text.append(next);
    }

    /** @param pageStarts filled with where each page starts, and the end of the text after the last one */
    static String joinPages(List<String> pages, int[] pageStarts) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < pages.size(); i++) {
            append(text, pages.get(i), false);
            pageStarts[i + 1] = text.length();
        }
        return text.toString();
    }
}
