package com.msku.ceng.docaudio.data;

import java.util.List;
import java.util.Objects;

/** One entry of a book's contents. Saved when the book is opened, so its own screen can list them. */
public class Chapter {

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

    static boolean sameList(List<Chapter> some, List<Chapter> others) {
        if (some.size() != others.size()) return false;
        for (int i = 0; i < some.size(); i++) {
            Chapter one = some.get(i), other = others.get(i);
            if (!Objects.equals(one.title, other.title) || one.startOffset != other.startOffset
                    || one.sentenceIndex != other.sentenceIndex || one.page != other.page) return false;
        }
        return true;
    }
}
