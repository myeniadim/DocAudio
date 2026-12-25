package com.msku.ceng.docaudio.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.adapters.NoteListAdapter;
import com.msku.ceng.docaudio.data.AppDatabase;
import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.fragments.IdeaSheet;
import com.msku.ceng.docaudio.ui.Messages;
import com.msku.ceng.docaudio.ui.NoteDialogs;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lists the notes of one document and opens its mind map. Tapping a note returns to the reader at that sentence.
 */
public class NotesActivity extends AppCompatActivity implements NoteListAdapter.Listener {

    public static final String EXTRA_DOC_KEY = "docKey";
    public static final String EXTRA_DOC_TITLE = "docTitle";
    /** Set on the result: the character offset the reader should jump to. */
    public static final String EXTRA_OFFSET = "offset";

    private static final String FILTER_ALL = "ALL";

    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private final List<Note> allNotes = new ArrayList<>();
    private String filter = FILTER_ALL;
    private String docKey = "";
    private boolean changed = false;
    private boolean resultSet = false;

    private TextView notesOverline, notesEmpty;
    private TextView filterAll, filterText, filterWord, filterQuestion;
    private NoteListAdapter adapter;
    private final ActivityResultLauncher<Intent> mapLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), this::onMapClosed);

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
        findViewById(R.id.btnMap).setOnClickListener(v -> mapLauncher.launch(new Intent(this, MindMapActivity.class)
                .putExtra(EXTRA_DOC_KEY, docKey)
                .putExtra(EXTRA_DOC_TITLE, getIntent().getStringExtra(EXTRA_DOC_TITLE))));
        getSupportFragmentManager().setFragmentResultListener(IdeaSheet.REQUEST, this,
                (request, result) -> Messages.show(root, R.string.idea_added, null));
        filterAll.setOnClickListener(v -> setFilter(FILTER_ALL));
        filterText.setOnClickListener(v -> setFilter(Note.TYPE_TEXT));
        filterWord.setOnClickListener(v -> setFilter(Note.TYPE_WORD));
        filterQuestion.setOnClickListener(v -> setFilter(Note.TYPE_QUESTION));

        RecyclerView notesList = findViewById(R.id.notesList);
        notesList.setLayoutManager(new LinearLayoutManager(this));
        adapter = new NoteListAdapter(this);
        notesList.setAdapter(adapter);

        loadNotes();
    }

    @Override
    public void finish() {
        // Tell the reader to refresh its note marks when something was deleted.
        if (changed && !resultSet) {
            setResult(RESULT_OK, new Intent());
        }
        super.finish();
    }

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

        List<Object> shown = new ArrayList<>();
        for (Note note : allNotes) {
            if (FILTER_ALL.equals(filter) || filter.equals(note.type)) shown.add(note);
        }
        adapter.setItems(shown);
        notesEmpty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void styleFilter(TextView chip, String type) {
        chip.setBackgroundResource(type.equals(filter) ? R.drawable.bg_filter_selected : R.drawable.bg_filter_unselected);
    }

    @Override
    public void onOpen(Note note) {
        Intent result = new Intent();
        result.putExtra(EXTRA_OFFSET, note.startOffset);
        resultSet = true;
        setResult(RESULT_OK, result);
        finish();
    }

    // An idea was chosen to listen from: hand it on to the screen that opened the notes.
    private void onMapClosed(ActivityResult result) {
        Intent data = result.getData();
        if (result.getResultCode() != RESULT_OK || data == null) return;
        resultSet = true;
        setResult(RESULT_OK, data);
        finish();
    }

    @Override
    public void onAddToMap(Note note) {
        IdeaSheet.forNote(note).showOnce(getSupportFragmentManager());
    }

    @Override
    public void onDelete(Note note) {
        NoteDialogs.confirmDelete(this, note, () -> dbExecutor.execute(() -> {
            AppDatabase.get(this).noteDao().delete(note);
            runOnUiThread(() -> {
                changed = true;
                allNotes.remove(note);
                refresh();
            });
        }));
    }

    @Override
    protected void onDestroy() {
        dbExecutor.shutdown();
        super.onDestroy();
    }
}
