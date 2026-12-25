package com.msku.ceng.docaudio.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.Note;
import java.util.ArrayList;
import java.util.List;

/**
 * Shows note cards, optionally with a section heading per document. Used by the notes list of one
 * document and by the Notes tab, which groups the notes of all documents.
 */
public class NoteListAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    /** A heading above the notes of one document. */
    public static class Section {
        public final String title;
        public final int count;

        public Section(String title, int count) {
            this.title = title;
            this.count = count;
        }
    }

    public interface Listener {
        void onOpen(Note note);

        void onDelete(Note note);

        void onAddToMap(Note note);
    }

    private static final int TYPE_NOTE = 0;
    private static final int TYPE_SECTION = 1;

    private final Listener listener;
    private final List<Object> items = new ArrayList<>();

    public NoteListAdapter(Listener listener) {
        this.listener = listener;
    }

    /** Replaces the list. Items are {@link Note} or {@link Section} objects. */
    public void setItems(List<Object> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    public int size() {
        return items.size();
    }

    @Override
    public int getItemViewType(int position) {
        return items.get(position) instanceof Section ? TYPE_SECTION : TYPE_NOTE;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_SECTION) {
            return new SectionHolder(inflater.inflate(R.layout.item_section, parent, false));
        }
        return new NoteHolder(inflater.inflate(R.layout.item_note, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object item = items.get(position);
        if (holder instanceof SectionHolder) {
            ((SectionHolder) holder).bind((Section) item);
        } else {
            ((NoteHolder) holder).bind((Note) item);
        }
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private static class SectionHolder extends RecyclerView.ViewHolder {
        private final TextView title, count;

        SectionHolder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.sectionTitle);
            count = itemView.findViewById(R.id.sectionCount);
        }

        void bind(Section section) {
            title.setText(section.title);
            count.setText(itemView.getResources().getQuantityString(R.plurals.notes_count_short,
                    section.count, section.count));
        }
    }

    private class NoteHolder extends RecyclerView.ViewHolder {
        private final View card, bar;
        private final ImageView icon;
        private final TextView type, quote, title, body, goTo, delete, addToMap;

        NoteHolder(@NonNull View itemView) {
            super(itemView);
            card = itemView.findViewById(R.id.noteCard);
            bar = itemView.findViewById(R.id.noteBar);
            icon = itemView.findViewById(R.id.noteIcon);
            type = itemView.findViewById(R.id.noteType);
            quote = itemView.findViewById(R.id.noteQuote);
            title = itemView.findViewById(R.id.noteTitle);
            body = itemView.findViewById(R.id.noteBody);
            goTo = itemView.findViewById(R.id.noteGoTo);
            delete = itemView.findViewById(R.id.noteDelete);
            addToMap = itemView.findViewById(R.id.noteAddToMap);
        }

        void bind(Note note) {
            int background, accent, iconRes, label;
            switch (note.type) {
                case Note.TYPE_WORD:
                    background = R.drawable.bg_card_word;
                    accent = R.color.note_vocab;
                    iconRes = R.drawable.ic_word;
                    label = R.string.notes_type_word;
                    break;
                case Note.TYPE_QUESTION:
                    background = R.drawable.bg_card_question;
                    accent = R.color.note_question;
                    iconRes = R.drawable.ic_question;
                    label = R.string.notes_type_question;
                    break;
                default:
                    background = R.drawable.bg_card_text;
                    accent = R.color.note_text;
                    iconRes = R.drawable.ic_note;
                    label = R.string.notes_type_text;
                    break;
            }
            int accentColor = ContextCompat.getColor(itemView.getContext(), accent);
            card.setBackgroundResource(background);
            bar.setBackgroundColor(accentColor);
            icon.setImageResource(iconRes);
            type.setText(label);
            type.setTextColor(accentColor);
            goTo.setTextColor(accentColor);

            quote.setText("“" + (note.sentence == null ? "" : note.sentence) + "”");
            setOrHide(title, note.title);
            setOrHide(body, note.body);

            View.OnClickListener open = v -> listener.onOpen(note);
            itemView.setOnClickListener(open);
            goTo.setOnClickListener(open);
            delete.setOnClickListener(v -> listener.onDelete(note));
            addToMap.setOnClickListener(v -> listener.onAddToMap(note));
        }

        private void setOrHide(TextView view, String text) {
            boolean has = text != null && !text.isEmpty();
            view.setVisibility(has ? View.VISIBLE : View.GONE);
            view.setText(has ? text : "");
        }
    }
}
