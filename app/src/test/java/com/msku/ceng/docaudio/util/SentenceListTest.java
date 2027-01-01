package com.msku.ceng.docaudio.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.msku.ceng.docaudio.data.Chapter;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class SentenceListTest {

    @Test
    public void remembersWhereSentencesAre() {
        String text = "One. Two!  Three?";
        SentenceList list = SentenceList.of(text, Collections.emptyList());
        assertEquals(Arrays.asList("One.", "Two!", "Three?"), list.sentences);
        for (int i = 0; i < 3; i++) assertEquals(list.sentences.get(i), text.substring(list.starts[i], list.ends[i]));
    }

    @Test
    public void chapterStartsANewSentence() {
        Chapter chapter = new Chapter();
        chapter.startOffset = 6;
        SentenceList list = SentenceList.of("Title Text here.", Collections.singletonList(chapter));
        assertEquals(Arrays.asList("Title", "Text here."), list.sentences);
        assertEquals(1, chapter.sentenceIndex);
    }

    @Test
    public void longSentencesAreCut() {
        SentenceList list = SentenceList.of(String.join(" ", Collections.nCopies(300, "word")), Collections.emptyList());
        assertTrue(list.sentences.size() > 1);
        for (String sentence : list.sentences) assertTrue(sentence.length() <= 500);
    }
}
