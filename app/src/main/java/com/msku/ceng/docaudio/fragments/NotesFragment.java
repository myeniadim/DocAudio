package com.msku.ceng.docaudio.fragments;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.activities.ReaderActivity;
import com.msku.ceng.docaudio.adapters.NoteListAdapter;
import com.msku.ceng.docaudio.data.Book;
import com.msku.ceng.docaudio.data.BookFiles;
import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.data.Store;
import com.msku.ceng.docaudio.ui.Messages;
import com.msku.ceng.docaudio.ui.NoteDialogs;
import com.msku.ceng.docaudio.ui.SearchField;
import com.msku.ceng.docaudio.util.ReaderLauncher;
import com.msku.ceng.docaudio.util.SearchQuery;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The Notes tab: the notes of every document, grouped by document, with type filters. */
public class NotesFragment extends Fragment implements NoteListAdapter.Listener {

    private static final String FILTER_ALL = "ALL";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** Something was changed on another phone, or has just come in from the cloud. */
    private final Runnable reload = this::load;
    private final List<Note> allNotes = new ArrayList<>();
    private String filter = FILTER_ALL;
    private SearchQuery query = new SearchQuery("");

    private TextView notesEmpty;
    private TextView filterAll, filterText, filterWord, filterQuestion;
    private NoteListAdapter adapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_notes, container, false);
        notesEmpty = view.findViewById(R.id.notesEmpty);
        filterAll = view.findViewById(R.id.filterAll);
        filterText = view.findViewById(R.id.filterText);
        filterWord = view.findViewById(R.id.filterWord);
        filterQuestion = view.findViewById(R.id.filterQuestion);

        filterAll.setOnClickListener(v -> setFilter(FILTER_ALL));
        filterText.setOnClickListener(v -> setFilter(Note.TYPE_TEXT));
        filterWord.setOnClickListener(v -> setFilter(Note.TYPE_WORD));
        filterQuestion.setOnClickListener(v -> setFilter(Note.TYPE_QUESTION));
        new SearchField(this, view, R.id.btnNotesSearch, R.string.search_notes_hint, typed -> {
            query = typed;
            refresh();
        });
        getChildFragmentManager().setFragmentResultListener(IdeaSheet.REQUEST, getViewLifecycleOwner(), (request, result) ->
                Messages.show(view, R.string.idea_added, requireActivity().findViewById(R.id.bottomNav)));

        RecyclerView list = view.findViewById(R.id.notesList);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new NoteListAdapter(this);
        list.setAdapter(adapter);
        refresh();
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        Store.observe(reload);
        load();
    }

    @Override
    public void onPause() {
        Store.stopObserving(reload);
        super.onPause();
    }

    @Override
    public void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    private void load() {
        final Context app = requireContext().getApplicationContext();
        executor.execute(() -> {
            List<Note> notes = Store.get(app).notesWithText();
            if (getActivity() == null) return;
            requireActivity().runOnUiThread(() -> {
                if (!isAdded()) return;
                allNotes.clear();
                allNotes.addAll(notes);
                refresh();
            });
        });
    }

    private void setFilter(String newFilter) {
        filter = newFilter;
        refresh();
    }

    // The notes the search finds: in the note itself, its sentence or the title of its document.
    private List<Note> foundNotes() {
        if (query.isEmpty()) return allNotes;
        List<Note> found = new ArrayList<>();
        for (Note note : allNotes) {
            if (query.matches(note.title, note.body, note.sentence, titleOf(note))) found.add(note);
        }
        return found;
    }

    private static int countOf(List<Note> notes, String type) {
        int count = 0;
        for (Note note : notes) {
            if (type.equals(note.type)) count++;
        }
        return count;
    }

    private void refresh() {
        List<Note> notes = foundNotes();
        filterAll.setText(getString(R.string.notes_filter_all, notes.size()));
        filterText.setText(getString(R.string.notes_filter_text, countOf(notes, Note.TYPE_TEXT)));
        filterWord.setText(getString(R.string.notes_filter_word, countOf(notes, Note.TYPE_WORD)));
        filterQuestion.setText(getString(R.string.notes_filter_question, countOf(notes, Note.TYPE_QUESTION)));
        styleFilter(filterAll, FILTER_ALL);
        styleFilter(filterText, Note.TYPE_TEXT);
        styleFilter(filterWord, Note.TYPE_WORD);
        styleFilter(filterQuestion, Note.TYPE_QUESTION);

        // One heading per document, followed by its notes that pass the filter.
        Map<String, List<Note>> byDocument = new LinkedHashMap<>();
        for (Note note : notes) {
            if (!FILTER_ALL.equals(filter) && !filter.equals(note.type)) continue;
            List<Note> group = byDocument.get(note.docKey);
            if (group == null) {
                group = new ArrayList<>();
                byDocument.put(note.docKey, group);
            }
            group.add(note);
        }
        List<Object> shown = new ArrayList<>();
        for (List<Note> group : byDocument.values()) {
            shown.add(new NoteListAdapter.Section(titleOf(group.get(0)), group.size()));
            shown.addAll(group);
        }
        adapter.setItems(shown);
        notesEmpty.setText(query.isEmpty() ? R.string.notes_tab_empty : R.string.search_notes_none);
        notesEmpty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // The built-in samples are named like in the library, whatever title the note was saved with.
    private String titleOf(Note note) {
        if (Book.isSample(note.docKey)) {
            return getString(Book.SAMPLE_ENGLISH.equals(note.docKey) ? R.string.library_sample_english
                    : R.string.library_sample_turkish);
        }
        return note.docTitle == null || note.docTitle.isEmpty() ? getString(R.string.library_untitled) : note.docTitle;
    }

    private void styleFilter(TextView chip, String type) {
        chip.setBackgroundResource(type.equals(filter) ? R.drawable.bg_filter_selected : R.drawable.bg_filter_unselected);
    }

    // Opens the document the note belongs to, at the noted sentence. The book's own screen gets the file when
    // that is not on this phone.
    @Override
    public void onOpen(Note note) {
        if (!Book.isSample(note.docKey) && BookFiles.find(requireContext(), note.docKey) == null) {
            openDetail(note.docKey);
            return;
        }
        Intent intent = ReaderLauncher.forDocument(requireContext(), note.docKey);
        intent.putExtra(ReaderActivity.EXTRA_JUMP_OFFSET, note.startOffset);
        startActivity(intent);
    }

    private void openDetail(String docKey) {
        if (getParentFragmentManager().isStateSaved()) return;
        Messages.show(requireActivity().findViewById(R.id.main), R.string.book_not_here,
                requireActivity().findViewById(R.id.bottomNav));
        getParentFragmentManager().beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.fragmentContainer, BookDetailFragment.newInstance(docKey))
                .addToBackStack(null)
                .commit();
    }

    @Override
    public void onAddToMap(Note note) {
        IdeaSheet.forNote(note).showOnce(getChildFragmentManager());
    }

    @Override
    public void onDelete(Note note) {
        final Context app = requireContext().getApplicationContext();
        NoteDialogs.confirmDelete(requireContext(), note, () -> {
            Store.get(app).deleteNote(note);
            allNotes.remove(note);
            if (isAdded()) refresh();
        });
    }
}
