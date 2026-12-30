package com.msku.ceng.docaudio.util;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;

public class OcrTextTest {

    private static String join(boolean sameBlock, String... pieces) {
        StringBuilder text = new StringBuilder();
        for (String piece : pieces) OcrText.append(text, piece, sameBlock);
        return text.toString();
    }

    @Test
    public void dividedWordIsPutTogether() {
        assertEquals("a wonderful day", join(true, "a wonder-", "ful day"));
        assertEquals("1990 -\nto", join(true, "1990 -", "to"));
    }

    @Test
    public void newBlockIsAParagraphUnlessTheSentenceGoesOn() {
        assertEquals("Title\n\nFirst line", join(false, "Title", "First line"));
        assertEquals("the man\nwho left", join(false, "the man", "who left"));
        assertEquals("The end.\n\nnext", join(false, "The end.", "next"));
    }

    @Test
    public void pagesKeepTheirStartsAndEmptyOnesAddNothing() {
        int[] starts = new int[4];
        String text = OcrText.joinPages(Arrays.asList("He went", "", "home."), starts);
        assertEquals("He went\nhome.", text);
        assertArrayEquals(new int[]{0, 7, 7, 13}, starts);
    }
}
