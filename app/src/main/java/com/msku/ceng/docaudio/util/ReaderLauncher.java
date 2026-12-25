package com.msku.ceng.docaudio.util;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import com.msku.ceng.docaudio.activities.ReaderActivity;
import com.msku.ceng.docaudio.data.Book;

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

    /**
     * @param docKey the document's URI string, or "sample-tr" / "sample-en" for the built-in samples
     */
    public static Intent forDocument(Context context, String docKey) {
        Intent intent = new Intent(context, ReaderActivity.class);
        if (docKey.startsWith("sample-")) {
            intent.putExtra(ReaderActivity.EXTRA_SAMPLE_LANGUAGE, docKey.endsWith("-en") ? "en" : "tr");
        } else {
            intent.setData(Uri.parse(docKey));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        return intent;
    }
}
