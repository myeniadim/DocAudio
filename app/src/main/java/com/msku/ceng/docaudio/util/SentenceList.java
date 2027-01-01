package com.msku.ceng.docaudio.util;

import com.msku.ceng.docaudio.data.Chapter;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;

/** The sentences of a text, in reading order, and where each one sits in it. */
public final class SentenceList {

    // Keeps every TTS request well below TextToSpeech.getMaxSpeechInputLength().
    private static final int MAX_SENTENCE_LENGTH = 500;

    public final List<String> sentences;
    public final int[] starts;
    /** End exclusive. */
    public final int[] ends;

    private SentenceList(List<String> sentences, List<Integer> startList) {
        this.sentences = sentences;
        starts = new int[sentences.size()];
        ends = new int[sentences.size()];
        for (int i = 0; i < sentences.size(); i++) {
            starts[i] = startList.get(i);
            ends[i] = starts[i] + sentences.get(i).length();
        }
    }

    /** Splits the text, and sets the sentenceIndex of every chapter. */
    public static SentenceList of(String text, List<Chapter> chapters) {
        List<String> sentences = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        // A chapter always starts a new sentence, also when the text before it has no full stop.
        int partStart = 0;
        for (Chapter chapter : chapters) {
            splitPart(text, partStart, chapter.startOffset, sentences, starts);
            chapter.sentenceIndex = sentences.size();
            partStart = chapter.startOffset;
        }
        splitPart(text, partStart, text.length(), sentences, starts);
        return new SentenceList(sentences, starts);
    }

    private static void splitPart(String text, int start, int end, List<String> sentences, List<Integer> starts) {
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) end--;
        Matcher matcher = Sentences.BREAK.matcher(text).region(start, end);
        while (matcher.find()) {
            addSegment(text, start, matcher.start(), sentences, starts);
            start = matcher.end();
        }
        addSegment(text, start, end, sentences, starts);
    }

    private static void addSegment(String text, int start, int end, List<String> sentences, List<Integer> starts) {
        while (start < end) {
            int chunkEnd = end;
            if (end - start > MAX_SENTENCE_LENGTH) {
                int lastSpace = text.lastIndexOf(' ', start + MAX_SENTENCE_LENGTH);
                chunkEnd = lastSpace > start ? lastSpace : start + MAX_SENTENCE_LENGTH;
            }
            if (chunkEnd > start) {
                sentences.add(text.substring(start, chunkEnd));
                starts.add(start);
            }
            start = chunkEnd;
            while (start < end && Character.isWhitespace(text.charAt(start))) start++;
        }
    }
}
