package com.msku.ceng.docaudio.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;

import java.util.List;

/** One entry of a book's contents. Saved when the book is opened, so its own screen can list them. */
@Entity(tableName = "chapters", primaryKeys = {"docKey", "position"})
public class Chapter {

    @NonNull
    public String docKey = "";

    /** Place in the list, from 0. */
    public int position;

    public String title;

    /** Where the chapter starts in the text. */
    public int startOffset;
    public int sentenceIndex;

    /** Page number, or 0 for documents without pages. */
    public int page;

    /** The chapter a sentence belongs to, or -1 when it comes before the first one. */
    public static int indexAt(List<Chapter> chapters, int sentenceIndex) {
        int index = -1;
        for (int i = 0; i < chapters.size(); i++) {
            if (chapters.get(i).sentenceIndex > sentenceIndex) break;
            index = i;
        }
        return index;
    }
}
