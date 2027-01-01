package com.msku.ceng.docaudio.data;

import androidx.annotation.NonNull;

import com.google.firebase.firestore.Exclude;

import java.util.ArrayList;
import java.util.List;

/** A document the user has added (or one of the built-in samples), shown in the library. */
public class Book {

    public static final String KIND_PDF = "PDF";
    public static final String KIND_EPUB = "EPUB";
    public static final String KIND_TXT = "TXT";
    public static final String KIND_SAMPLE = "SAMPLE";

    /** The docKeys of the built-in samples. */
    public static final String SAMPLE_TURKISH = "sample-tr";
    public static final String SAMPLE_ENGLISH = "sample-en";

    /** The SHA-256 of the file (see {@link BookFiles}), or the key of a sample. */
    @NonNull
    public String docKey = "";

    public String title;

    @NonNull
    public String kind = KIND_PDF;

    /** The sentence the reader was at when the book was last closed. */
    public int sentenceIndex;
    public int sentenceCount;
    /** Read to the end, and not started again since. */
    public boolean finished;

    /** Language tag of the text, or null while the user has not chosen one. */
    public String language;

    /** The id of the file in the user's Google Drive, or null when it is not there. */
    public String driveId;

    /** The contents, in reading order. Filled in when the book is opened. */
    @NonNull
    public List<Chapter> chapters = new ArrayList<>();

    public long lastOpenedAt;
    public long addedAt;

    @Exclude
    public boolean isSample() {
        return isSample(docKey);
    }

    public static boolean isSample(String docKey) {
        return SAMPLE_TURKISH.equals(docKey) || SAMPLE_ENGLISH.equals(docKey);
    }

    /** Reading progress from 0 to 100. */
    public int percent() {
        if (finished) return 100;
        if (sentenceCount <= 0) return 0;
        return Math.min(100, Math.round(100f * (sentenceIndex + 1) / sentenceCount));
    }

    /** Whether the reader stopped somewhere in the middle. */
    public boolean hasProgress() {
        return !finished && sentenceCount > 0 && sentenceIndex > 0;
    }
}
