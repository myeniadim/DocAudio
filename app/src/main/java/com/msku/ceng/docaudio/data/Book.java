package com.msku.ceng.docaudio.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/** A document the user has added (or one of the built-in samples), shown in the library. */
@Entity(tableName = "books")
public class Book {

    public static final String KIND_PDF = "PDF";
    public static final String KIND_EPUB = "EPUB";
    public static final String KIND_TXT = "TXT";
    public static final String KIND_SAMPLE = "SAMPLE";

    /** The document's URI, or "sample-tr" / "sample-en". It is also the docKey of its notes. */
    @PrimaryKey
    @NonNull
    public String docKey = "";

    public String title;

    @NonNull
    public String kind = KIND_PDF;

    /** The sentence the reader was at when the book was last closed. */
    public int sentenceIndex;
    public int sentenceCount;

    /** Language tag of the text, or null while the user has not chosen one. */
    public String language;

    public long lastOpenedAt;
    public long addedAt;

    public boolean isSample() {
        return KIND_SAMPLE.equals(kind);
    }

    /** Reading progress from 0 to 100. */
    public int percent() {
        if (sentenceCount <= 0) return 0;
        return Math.min(100, Math.round(100f * (sentenceIndex + 1) / sentenceCount));
    }

    public boolean hasProgress() {
        return sentenceCount > 0 && sentenceIndex > 0;
    }
}
