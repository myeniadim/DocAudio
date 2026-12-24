package com.msku.ceng.docaudio.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * A note attached to a piece of text in a document. It remembers where the text is (character
 * offsets) and the quoted text itself, so a changed extraction can be detected later.
 */
@Entity(tableName = "notes", indices = {@Index("docKey")})
public class Note {

    public static final String TYPE_HIGHLIGHT = "HIGHLIGHT";
    public static final String TYPE_TEXT = "TEXT";
    public static final String TYPE_WORD = "WORD";
    public static final String TYPE_QUESTION = "QUESTION";

    @PrimaryKey(autoGenerate = true)
    public long id;

    /** Identifies the document: its URI, or "sample-tr" / "sample-en" for the built-in samples. */
    @NonNull
    public String docKey = "";

    public String docTitle;

    @NonNull
    public String type = TYPE_TEXT;

    public int startOffset;
    public int endOffset;

    /** The selected text. */
    public String quote;

    /** The sentence the selection sits in. */
    public String sentence;

    /** The word (for a word note) or the question (for a question note); empty for a text note. */
    public String title;

    /** The note text, the word's meaning, or the answer. */
    public String body;

    public boolean addToPractice;

    /** The Leitner box of the practice card (1 to 3), see {@link com.msku.ceng.docaudio.util.Leitner}. */
    @ColumnInfo(defaultValue = "1")
    public int practiceBox = 1;

    /** When the card is due again, in milliseconds. 0 for a new card, which is due at once. */
    @ColumnInfo(defaultValue = "0")
    public long practiceDueAt;

    public long createdAt;
}
