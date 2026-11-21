package com.msku.ceng.docaudio.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.Note;

/** The delete confirmation shared by the notes list and the Notes tab. */
public final class NoteDialogs {

    private NoteDialogs() { }

    public static void confirmDelete(Context context, Note note, Runnable onConfirm) {
        View view = LayoutInflater.from(context).inflate(R.layout.dialog_delete_note, null);
        String label = note.title != null && !note.title.isEmpty() ? note.title
                : note.body != null && !note.body.isEmpty() ? note.body : note.quote;
        if (label == null) label = "";
        if (label.length() > 40) label = label.substring(0, 40) + "…";
        ((TextView) view.findViewById(R.id.deleteMessage))
                .setText(context.getString(R.string.notes_delete_message, label));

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
