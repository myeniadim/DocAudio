package com.msku.ceng.docaudio.util;

import java.text.Normalizer;
import java.util.Locale;

/** What the user typed to search for. A text matches when it contains every word of it. */
public final class SearchQuery {

    private final String[] words;

    public SearchQuery(String typed) {
        String folded = fold(typed).trim();
        words = folded.isEmpty() ? new String[0] : folded.split("\\s+");
    }

    public boolean isEmpty() {
        return words.length == 0;
    }

    /** Each word may be in another one of the texts. Null texts are skipped. */
    public boolean matches(String... texts) {
        StringBuilder all = new StringBuilder();
        for (String text : texts) {
            if (text != null) all.append(fold(text)).append('\n');
        }
        for (String word : words) {
            if (all.indexOf(word) < 0) return false;
        }
        return true;
    }

    // Capitals and accents make no difference, so "ogretmen" finds "Öğretmen". The Turkish ı has no accent
    // to take away, so it is replaced by hand.
    private static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{Mn}+", "")
                .toLowerCase(Locale.ROOT)
                .replace('ı', 'i');
    }
}
