package com.msku.ceng.docaudio.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

public class TextDecoderTest {

    private static final String TEXT = "I\u015f\u0131k ve g\u00f6lge. \u00c7ocuk ko\u015fuyordu.";

    @Test
    public void readsUtf8() {
        assertEquals(TEXT, TextDecoder.decode(TEXT.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    public void readsOldTurkishFiles() {
        assertEquals(TEXT, TextDecoder.decode(TEXT.getBytes(Charset.forName("windows-1254"))));
    }

    @Test
    public void readsUtf16WithAMark() {
        assertEquals(TEXT, TextDecoder.decode(("\uFEFF" + TEXT).getBytes(StandardCharsets.UTF_16LE)));
        assertEquals(TEXT, TextDecoder.decode(("\uFEFF" + TEXT).getBytes(StandardCharsets.UTF_16BE)));
    }

    @Test
    public void oneDamagedLetterKeepsUtf8() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] text = TEXT.getBytes(StandardCharsets.UTF_8);
        bytes.write(text, 0, text.length);
        bytes.write(0xFE);
        assertEquals(TEXT + "\uFFFD", TextDecoder.decode(bytes.toByteArray()));
    }

    @Test
    public void readsAnEmptyFile() {
        assertEquals("", TextDecoder.decode(new byte[0]));
    }
}
