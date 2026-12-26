package com.msku.ceng.docaudio.util;

import android.content.Context;
import android.content.Intent;
import com.msku.ceng.docaudio.activities.ReaderActivity;
import com.msku.ceng.docaudio.data.Book;
import com.msku.ceng.docaudio.data.Chapter;

/** Builds the intent that opens a document in the reader, from a docKey. */
public final class ReaderLauncher {

    private ReaderLauncher() { }

    /** Opens the book at the sentence where the reader stopped last time. */
    public static Intent forBook(Context context, Book book) {
        Intent intent = forDocument(context, book.docKey);
        if (book.hasProgress()) {
            intent.putExtra(ReaderActivity.EXTRA_RESUME_SENTENCE, book.sentenceIndex);
        }
        return intent;
    }

    /** Opens the book at the start of the chapter and reads from there. */
    public static Intent forChapter(Context context, String docKey, Chapter chapter) {
        Intent intent = forDocument(context, docKey);
        intent.putExtra(ReaderActivity.EXTRA_JUMP_OFFSET, chapter.startOffset);
        intent.putExtra(ReaderActivity.EXTRA_PLAY, true);
        return intent;
    }

    public static Intent forDocument(Context context, String docKey) {
        return new Intent(context, ReaderActivity.class).putExtra(ReaderActivity.EXTRA_DOC_KEY, docKey);
    }
}
