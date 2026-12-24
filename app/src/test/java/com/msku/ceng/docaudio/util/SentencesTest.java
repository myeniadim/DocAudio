package com.msku.ceng.docaudio.util;

import static org.junit.Assert.assertArrayEquals;

import org.junit.Test;

public class SentencesTest {

    @Test
    public void latinTextBreaksAfterPunctuationAndSpace() {
        assertArrayEquals(new String[]{"It costs 3.5 euros.", "Really?", "Yes!"},
                Sentences.BREAK.split("It costs 3.5 euros. Really? Yes!"));
    }

    @Test
    public void blankLineIsABreak() {
        assertArrayEquals(new String[]{"Title", "First line"}, Sentences.BREAK.split("Title\n\nFirst line"));
    }

    @Test
    public void japaneseAndChineseNeedNoSpace() {
        assertArrayEquals(new String[]{"今日は晴れです。", "本を読みます。"},
                Sentences.BREAK.split("今日は晴れです。本を読みます。"));
        assertArrayEquals(new String[]{"「行こう！」と言った。"}, Sentences.BREAK.split("「行こう！」と言った。"));
        assertArrayEquals(new String[]{"真的吗！？", "是的。"}, Sentences.BREAK.split("真的吗！？是的。"));
    }

    @Test
    public void arabicAndHindiPunctuation() {
        assertArrayEquals(new String[]{"كيف حالك؟", "أنا بخير."}, Sentences.BREAK.split("كيف حالك؟ أنا بخير."));
        assertArrayEquals(new String[]{"यह किताब है।", "मैं पढ़ता हूँ।"},
                Sentences.BREAK.split("यह किताब है। मैं पढ़ता हूँ।"));
    }
}
