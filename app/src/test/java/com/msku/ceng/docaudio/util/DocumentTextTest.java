package com.msku.ceng.docaudio.util;

import static org.junit.Assert.assertEquals;

import com.msku.ceng.docaudio.data.Chapter;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class DocumentTextTest {

    private static Chapter chapter(String title, int offset) {
        Chapter chapter = new Chapter();
        chapter.title = title;
        chapter.startOffset = offset;
        return chapter;
    }

    @Test
    public void joinsWrappedLinesAndKeepsParagraphs() {
        assertEquals("One two.\n\nThree.",
                DocumentText.of("  One\r\n two. \n\n\n\nThree.\n", Collections.emptyList()).text);
    }

    @Test
    public void chaptersMoveWithTheCleanText() {
        String raw = "\n\n  Intro   text\n\n\n\nOne\nfirst\n\nTwo";
        DocumentText document = DocumentText.of(raw, Arrays.asList(
                chapter("Two", raw.indexOf("Two")), chapter("One", raw.indexOf("One") - 2),
                chapter("Same place", raw.indexOf("One")), chapter("Past the end", raw.length())));
        assertEquals(2, document.chapters.size());
        assertEquals(document.text.indexOf("One"), document.chapters.get(0).startOffset);
        assertEquals(document.text.indexOf("Two"), document.chapters.get(1).startOffset);
        assertEquals("Two", document.chapters.get(1).title);
    }

    @Test
    public void findsAPdfTitleOnItsPage() {
        String raw = "end of the last chapter\nCHAPTER  2\nThe Road\nText";
        assertEquals(raw.indexOf("CHAPTER"), PdfText.findTitle(raw, 0, raw.length(), "Chapter 2 The road"));
        assertEquals(5, PdfText.findTitle(raw, 5, raw.length(), "Missing"));
    }

    @Test
    public void currentChapter() {
        Chapter first = chapter("a", 0), second = chapter("b", 0);
        first.sentenceIndex = 2;
        second.sentenceIndex = 9;
        assertEquals(-1, Chapter.indexAt(Arrays.asList(first, second), 1));
        assertEquals(0, Chapter.indexAt(Arrays.asList(first, second), 8));
        assertEquals(1, Chapter.indexAt(Arrays.asList(first, second), 9));
    }
}
