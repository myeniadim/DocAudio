package com.msku.ceng.docaudio.ui;

import android.view.View;
import android.widget.TextView;

import com.msku.ceng.docaudio.R;

/** Fills a chapter row (item_chapter), used in the contents sheet and on the book's own screen. */
public final class ChapterRow {

    private ChapterRow() { }

    /** @param index place in the list, from 0 */
    public static void bind(View row, int index, String title, boolean current) {
        ((TextView) row.findViewById(R.id.chapterNumber)).setText(String.valueOf(index + 1));
        ((TextView) row.findViewById(R.id.chapterTitle)).setText(title);
        row.setSelected(current);
    }
}
