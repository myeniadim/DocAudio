package com.msku.ceng.docaudio.util;

import com.msku.ceng.docaudio.data.Chapter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The text of a document as the reader shows it, and where its chapters start. */
public final class DocumentText {

    public final String text;
    /** In reading order. Empty when the document has no contents. */
    public final List<Chapter> chapters;

    private DocumentText(String text, List<Chapter> chapters) {
        this.text = text;
        this.chapters = chapters;
    }

    /** @param chapters their startOffset points into the raw text; it is changed to fit the clean one */
    public static DocumentText of(String raw, List<Chapter> chapters) {
        String text = normalize(raw);
        List<Chapter> sorted = new ArrayList<>(chapters);
        Collections.sort(sorted, (a, b) -> Integer.compare(a.startOffset, b.startOffset));

        // Cleaning up only touches white space, so the same number of other characters comes before a
        // chapter in both texts.
        List<Chapter> kept = new ArrayList<>();
        int rawAt = 0, textAt = 0, rawCount = 0, textCount = 0, last = -1;
        for (Chapter chapter : sorted) {
            for (; rawAt < chapter.startOffset; rawAt++) {
                if (isVisible(raw.charAt(rawAt))) rawCount++;
            }
            for (; textAt < text.length(); textAt++) {
                if (!isVisible(text.charAt(textAt))) continue;
                if (textCount == rawCount) break;
                textCount++;
            }
            if (textAt >= text.length() || textAt == last) continue;
            chapter.startOffset = textAt;
            chapter.position = kept.size();
            kept.add(chapter);
            last = textAt;
        }
        return new DocumentText(text, kept);
    }

    private static boolean isVisible(char c) {
        return c > ' ' && c != '\u00A0';
    }

    // Joins hard-wrapped lines into paragraphs and keeps blank lines as paragraph breaks.
    // Notes are stored by their place in this text, so a change here would lose their marks.
    private static String normalize(String raw) {
        return raw.replace("\r", "")
                .replaceAll("[ \t\u00A0]+", " ")
                .replaceAll(" ?\n ?", "\n")
                .replaceAll("(?<!\n)\n(?!\n)", " ")
                .replaceAll("\n{3,}", "\n\n")
                .trim();
    }
}
