package com.msku.ceng.docaudio.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/** One box of a book's mind map, written by the user. */
@Entity(tableName = "ideas", indices = {@Index("docKey")})
public class Idea {

    /** {@link #parentId} of an idea that is connected to the book itself. */
    public static final long BOOK = 0;

    /** {@link #startOffset} of an idea that does not come from a sentence. */
    public static final int NO_SENTENCE = -1;

    @PrimaryKey(autoGenerate = true)
    public long id;

    /** The document, see {@link Note#docKey}. */
    @NonNull
    public String docKey = "";

    /** The idea this one is connected to, or {@link #BOOK}. */
    public long parentId = BOOK;

    @NonNull
    public String text = "";

    /** Where the idea comes from in the text, or {@link #NO_SENTENCE}. */
    public int startOffset = NO_SENTENCE;

    /** The sentence the idea comes from, or null. */
    public String quote;

    public boolean hasSentence() {
        return startOffset >= 0;
    }
}
