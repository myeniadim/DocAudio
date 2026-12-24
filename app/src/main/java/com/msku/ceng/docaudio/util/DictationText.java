package com.msku.ceng.docaudio.util;

import java.util.Locale;

/** Fits dictated words into the text that is already in a field. */
public final class DictationText {

    private DictationText() { }

    /**
     * Adds the spaces and the capital letter the spoken words need between the text before and after them.
     *
     * @return the text to insert, empty when nothing was said
     */
    public static String fit(String before, String spoken, String after, Locale locale) {
        String words = spoken.trim();
        if (words.isEmpty()) return "";
        if (startsSentence(before)) {
            int first = words.offsetByCodePoints(0, 1);
            words = words.substring(0, first).toUpperCase(locale) + words.substring(first);
        }
        boolean spaceBefore = !before.isEmpty() && !Character.isWhitespace(before.charAt(before.length() - 1));
        boolean spaceAfter = !after.isEmpty() && Character.isLetterOrDigit(after.charAt(0));
        return (spaceBefore ? " " : "") + words + (spaceAfter ? " " : "");
    }

    private static boolean startsSentence(String before) {
        String text = before.trim();
        return text.isEmpty() || ".?!…".indexOf(text.charAt(text.length() - 1)) >= 0;
    }
}
