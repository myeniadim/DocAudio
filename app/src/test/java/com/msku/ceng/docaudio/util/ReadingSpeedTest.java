package com.msku.ceng.docaudio.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ReadingSpeedTest {

    @Test
    public void label_showsNoNeedlessZeros() {
        assertEquals("1x", ReadingSpeed.label(100));
        assertEquals("2x", ReadingSpeed.label(200));
        assertEquals("0.5x", ReadingSpeed.label(50));
        assertEquals("1.5x", ReadingSpeed.label(150));
    }

    @Test
    public void label_keepsBothDecimals() {
        assertEquals("0.75x", ReadingSpeed.label(75));
        assertEquals("1.25x", ReadingSpeed.label(125));
        assertEquals("1.05x", ReadingSpeed.label(105));
    }
}
