package com.msku.ceng.docaudio.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.StringRes;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.Book;
import com.msku.ceng.docaudio.data.Idea;
import com.msku.ceng.docaudio.data.Note;

/** Confirmations before something is lost: a note, an idea, a book, or changes that are not saved yet. */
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

    /** @param under how many ideas are connected to it; they are deleted as well */
    public static void confirmDeleteIdea(Context context, Idea idea, int under, Runnable onConfirm) {
        String message = under == 0 ? context.getString(R.string.idea_delete_message, idea.text)
                : context.getResources().getQuantityString(R.plurals.idea_delete_message_with_ideas,
                        under, under, idea.text);
        show(context, R.string.idea_delete_title, message, R.string.notes_delete, onConfirm);
    }

    /** @param noteCount how many notes the book has, not counting highlights */
    public static void confirmDeleteBook(Context context, Book book, int noteCount, Runnable onConfirm) {
        String title = book.title == null ? "" : book.title;
        show(context, R.string.library_remove_title,
                context.getString(R.string.library_remove_message, title, noteCount),
                R.string.library_remove_confirm, onConfirm);
    }

    /** @param message what would be lost by signing out now */
    public static void confirmSignOut(Context context, @StringRes int message, Runnable onConfirm) {
        show(context, R.string.sign_out_title, context.getString(message), R.string.sign_out, onConfirm);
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
