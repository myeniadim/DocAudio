package com.msku.ceng.docaudio.util;

import java.util.regex.Pattern;

/** Where one sentence ends and the next one starts, for any writing system. */
public final class Sentences {

    private Sentences() { }

    /**
     * End punctuation followed by whitespace, or a blank line. Chinese and Japanese put no space between
     * sentences, so there the full stop is enough (a closing quote still belongs to the sentence).
     */
    public static final Pattern BREAK = Pattern.compile(
            "(?<=[.!?؟।])\\s+|(?<=[。！？])(?![。！？」』”）])\\s*|\\n\\s*\\n");
}
