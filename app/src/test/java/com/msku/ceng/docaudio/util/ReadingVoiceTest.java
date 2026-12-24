package com.msku.ceng.docaudio.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

public class ReadingVoiceTest {

    @Test
    public void sample_isTheSentenceItself() {
        String sentence = "This sentence is long enough to judge a voice by.";
        assertEquals(sentence, ReadingVoice.sample(Arrays.asList("First.", sentence, "Last."), 1));
    }

    @Test
    public void sample_addsSentencesToAShortOne() {
        assertEquals("1. The next sentence says a little more than that.",
                ReadingVoice.sample(Arrays.asList("1.", "The next sentence says a little more than that.", "Last."), 0));
    }

    @Test
    public void sample_endsWithTheDocument() {
        assertEquals("End.", ReadingVoice.sample(Arrays.asList("First.", "End."), 1));
    }

    @Test
    public void sample_cutsALongSentenceBetweenWords() {
        String sample = ReadingVoice.sample(Collections.singletonList(String.join(" ", Collections.nCopies(100, "word"))), 0);
        assertTrue(sample.length() <= 160);
        assertTrue(sample.endsWith(" word"));
    }
}
