package com.msku.ceng.docaudio;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Lists the notes of one document. Tapping a note returns to the reader at that sentence. */
public class NotesActivity extends AppCompatActivity {

    public static final String EXTRA_DOC_KEY = "docKey";
    public static final String EXTRA_DOC_TITLE = "docTitle";
    /** Set on the result: the character offset the reader should jump to. */
    public static final String EXTRA_OFFSET = "offset";

    private static final String FILTER_ALL = "ALL";

    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private final List<Note> allNotes = new ArrayList<>();
    private final List<Note> shownNotes = new ArrayList<>();
    private String filter = FILTER_ALL;
    private String docKey = "";
    private boolean changed = false;

    private TextView notesOverline, notesEmpty;
    private TextView filterAll, filterText, filterWord, filterQuestion;
    private RecyclerView notesList;
    private NoteAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notes);

        View root = findViewById(R.id.notesRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        docKey = getIntent().getStringExtra(EXTRA_DOC_KEY);
        if (docKey == null) docKey = "";
        ((TextView) findViewById(R.id.notesTitle)).setText(getIntent().getStringExtra(EXTRA_DOC_TITLE));
        notesOverline = findViewById(R.id.notesOverline);
        notesEmpty = findViewById(R.id.notesEmpty);
        filterAll = findViewById(R.id.filterAll);
        filterText = findViewById(R.id.filterText);
        filterWord = findViewById(R.id.filterWord);
        filterQuestion = findViewById(R.id.filterQuestion);

        findViewById(R.id.btnNotesBack).setOnClickListener(v -> finish());
        filterAll.setOnClickListener(v -> setFilter(FILTER_ALL));
        filterText.setOnClickListener(v -> setFilter(Note.TYPE_TEXT));
        filterWord.setOnClickListener(v -> setFilter(Note.TYPE_WORD));
        filterQuestion.setOnClickListener(v -> setFilter(Note.TYPE_QUESTION));

        notesList = findViewById(R.id.notesList);
        notesList.setLayoutManager(new LinearLayoutManager(this));
        adapter = new NoteAdapter();
        notesList.setAdapter(adapter);

        loadNotes();
    }

    @Override
    public void finish() {
        // Tell the reader to refresh its note marks when something was deleted.
        if (changed && !isResultSet) {
            setResult(RESULT_OK, new Intent());
        }
        super.finish();
    }

    private boolean isResultSet = false;

    private void loadNotes() {
        dbExecutor.execute(() -> {
            List<Note> notes = AppDatabase.get(this).noteDao().forDocument(docKey);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                allNotes.clear();
                // Highlights carry no text of their own, so they are not listed.
                for (Note note : notes) {
                    if (!Note.TYPE_HIGHLIGHT.equals(note.type)) allNotes.add(note);
                }
                refresh();
            });
        });
    }

    private void setFilter(String newFilter) {
        filter = newFilter;
        refresh();
    }

    private int countOf(String type) {
        int count = 0;
        for (Note note : allNotes) {
            if (type.equals(note.type)) count++;
        }
        return count;
    }

    private void refresh() {
        notesOverline.setText(getResources().getQuantityString(R.plurals.notes_count, allNotes.size(), allNotes.size()));
        filterAll.setText(getString(R.string.notes_filter_all, allNotes.size()));
        filterText.setText(getString(R.string.notes_filter_text, countOf(Note.TYPE_TEXT)));
        filterWord.setText(getString(R.string.notes_filter_word, countOf(Note.TYPE_WORD)));
        filterQuestion.setText(getString(R.string.notes_filter_question, countOf(Note.TYPE_QUESTION)));
        styleFilter(filterAll, FILTER_ALL);
        styleFilter(filterText, Note.TYPE_TEXT);
        styleFilter(filterWord, Note.TYPE_WORD);
        styleFilter(filterQuestion, Note.TYPE_QUESTION);

        shownNotes.clear();
        for (Note note : allNotes) {
            if (FILTER_ALL.equals(filter) || filter.equals(note.type)) shownNotes.add(note);
        }
        adapter.notifyDataSetChanged();
        notesEmpty.setVisibility(shownNotes.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void styleFilter(TextView chip, String type) {
        chip.setBackgroundResource(type.equals(filter) ? R.drawable.bg_filter_selected : R.drawable.bg_filter_unselected);
    }

    private void goTo(Note note) {
        Intent result = new Intent();
        result.putExtra(EXTRA_OFFSET, note.startOffset);
        isResultSet = true;
        setResult(RESULT_OK, result);
        finish();
    }

    private void confirmDelete(Note note) {
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_delete_note, null);
        String label = note.title != null && !note.title.isEmpty() ? note.title
                : note.body != null && !note.body.isEmpty() ? note.body : note.quote;
        if (label == null) label = "";
        if (label.length() > 40) label = label.substring(0, 40) + "…";
        ((TextView) view.findViewById(R.id.deleteMessage)).setText(getString(R.string.notes_delete_message, label));

        AlertDialog dialog = new AlertDialog.Builder(this).setView(view).create();
        dialog.getWindow().setBackgroundDrawableResource(R.drawable.bg_dialog);
        view.findViewById(R.id.deleteCancel).setOnClickListener(v -> dialog.dismiss());
        view.findViewById(R.id.deleteConfirm).setOnClickListener(v -> {
            dialog.dismiss();
            deleteNote(note);
        });
        dialog.show();
    }

    private void deleteNote(Note note) {
        dbExecutor.execute(() -> {
            AppDatabase.get(this).noteDao().delete(note);
            runOnUiThread(() -> {
                changed = true;
                allNotes.remove(note);
                refresh();
            });
        });
    }

    @Override
    protected void onDestroy() {
        dbExecutor.shutdown();
        super.onDestroy();
    }

    private class NoteAdapter extends RecyclerView.Adapter<NoteAdapter.Holder> {

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_note, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            holder.bind(shownNotes.get(position));
        }

        @Override
        public int getItemCount() {
            return shownNotes.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            private final View card, bar;
            private final ImageView icon;
            private final TextView type, quote, title, body, goTo, delete;

            Holder(@NonNull View itemView) {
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

                View.OnClickListener open = v -> goTo(note);
                itemView.setOnClickListener(open);
                goTo.setOnClickListener(open);
                delete.setOnClickListener(v -> confirmDelete(note));
            }

            private void setOrHide(TextView view, String text) {
                boolean has = text != null && !text.isEmpty();
                view.setVisibility(has ? View.VISIBLE : View.GONE);
                view.setText(has ? text : "");
            }
        }
    }
}
