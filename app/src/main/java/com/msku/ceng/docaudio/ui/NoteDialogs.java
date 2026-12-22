package com.msku.ceng.docaudio.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.StringRes;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.Book;
import com.msku.ceng.docaudio.data.Note;

/** The delete confirmations: for a note (notes list and Notes tab) and for a book (library). */
public final class NoteDialogs {

    private NoteDialogs() { }

    public static void confirmDelete(Context context, Note note, Runnable onConfirm) {
        String label = note.title != null && !note.title.isEmpty() ? note.title
                : note.body != null && !note.body.isEmpty() ? note.body : note.quote;
        if (label == null) label = "";
        if (label.length() > 40) label = label.substring(0, 40) + "…";
        show(context, R.string.notes_delete_title, context.getString(R.string.notes_delete_message, label),
                R.string.notes_delete, onConfirm);
    }

    /** @param noteCount how many notes the book has, not counting highlights */
    public static void confirmDeleteBook(Context context, Book book, int noteCount, Runnable onConfirm) {
        String title = book.title == null ? "" : book.title;
        show(context, R.string.library_remove_title,
                context.getString(R.string.library_remove_message, title, noteCount),
                R.string.library_remove_confirm, onConfirm);
    }

    private static void show(Context context, @StringRes int title, String message, @StringRes int confirmLabel,
                             Runnable onConfirm) {
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_delete_note, null);
        ((TextView) view.findViewById(R.id.deleteTitle)).setText(title);
        ((TextView) view.findViewById(R.id.deleteMessage)).setText(message);
        ((TextView) view.findViewById(R.id.deleteConfirm)).setText(confirmLabel);

        AlertDialog dialog = new AlertDialog.Builder(context).setView(view).create();
        dialog.getWindow().setBackgroundDrawableResource(R.drawable.bg_dialog);
        view.findViewById(R.id.deleteCancel).setOnClickListener(v -> dialog.dismiss());
        view.findViewById(R.id.deleteConfirm).setOnClickListener(v -> {
            dialog.dismiss();
            onConfirm.run();
        });
        dialog.show();
    }
}
