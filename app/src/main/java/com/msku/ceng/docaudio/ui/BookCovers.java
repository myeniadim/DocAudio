package com.msku.ceng.docaudio.ui;

import android.content.Context;

import androidx.annotation.DrawableRes;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.Book;

/** The generated book covers: a colour that stays the same for a book, its kind and its first letter. */
public final class BookCovers {

    private static final int[] TONES = {R.drawable.bg_card_brand, R.drawable.bg_card_text,
            R.drawable.bg_card_word, R.drawable.bg_card_question, R.drawable.bg_card_sand};

    private BookCovers() { }

    @DrawableRes
    public static int tone(Book book) {
        return TONES[Math.abs(book.docKey.hashCode()) % TONES.length];
    }

    public static String kind(Context context, Book book) {
        return book.isSample() ? context.getString(R.string.library_kind_sample) : book.kind;
    }

    public static String initial(Book book) {
        return book.title == null || book.title.isEmpty() ? "?" : book.title.substring(0, 1).toUpperCase();
    }
}
