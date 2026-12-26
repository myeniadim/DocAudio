package com.msku.ceng.docaudio.data;

import androidx.annotation.NonNull;

import com.google.firebase.firestore.DocumentId;

/** One box of a book's mind map, written by the user. */
public class Idea {

    /** {@link #parentId} of an idea that is connected to the book itself. */
    public static final String BOOK = "";

    /** {@link #startOffset} of an idea that does not come from a sentence. */
    public static final int NO_SENTENCE = -1;

    /** Given by {@link Store} when the idea is saved; null until then. */
    @DocumentId
    public String id;

    /** The book it belongs to, see {@link Book#docKey}. */
    @NonNull
    public String docKey = "";

    /** The idea this one is connected to, or {@link #BOOK}. */
    @NonNull
    public String parentId = BOOK;

    @NonNull
    public String text = "";

    /** Where the idea comes from in the text, or {@link #NO_SENTENCE}. */
    public int startOffset = NO_SENTENCE;

    /** The sentence the idea comes from, or null. */
    public String quote;

    public long createdAt;

    public boolean hasSentence() {
        return startOffset >= 0;
    }
}
