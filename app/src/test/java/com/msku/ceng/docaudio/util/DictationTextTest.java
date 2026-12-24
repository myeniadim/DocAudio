package com.msku.ceng.docaudio.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Locale;

public class DictationTextTest {

    private static final Locale TURKISH = new Locale("tr", "TR");

    @Test
    public void emptyFieldStartsWithACapital() {
        assertEquals("Same idea", DictationText.fit("", "same idea", "", Locale.US));
    }

    @Test
    public void turkishCapitalIKeepsItsDot() {
        assertEquals("İyi fikir", DictationText.fit("", "iyi fikir", "", TURKISH));
        assertEquals("Işık", DictationText.fit("", "ışık", "", TURKISH));
    }

    @Test
    public void continuesASentenceWithASpace() {
        assertEquals(" different tone", DictationText.fit("Same idea,", "different tone", "", Locale.US));
        assertEquals("different tone", DictationText.fit("Same idea, ", "different tone", "", Locale.US));
    }

    @Test
    public void newSentenceStartsWithACapital() {
        assertEquals(" Compare it", DictationText.fit("Same idea.", "compare it", "", Locale.US));
    }

    @Test
    public void keepsASpaceBeforeTheNextWordOnly() {
        assertEquals("very ", DictationText.fit("It is ", "very", "good", Locale.US));
        assertEquals("good", DictationText.fit("It is ", "good", ".", Locale.US));
    }

    @Test
    public void silenceInsertsNothing() {
        assertEquals("", DictationText.fit("Same idea", "  ", "", Locale.US));
    }
}
