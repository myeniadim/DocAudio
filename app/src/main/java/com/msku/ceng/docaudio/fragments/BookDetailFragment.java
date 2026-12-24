package com.msku.ceng.docaudio.fragments;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.activities.NotesActivity;
import com.msku.ceng.docaudio.activities.PracticeActivity;
import com.msku.ceng.docaudio.activities.ReaderActivity;
import com.msku.ceng.docaudio.data.AppDatabase;
import com.msku.ceng.docaudio.data.Book;
import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.playback.ReadingService;
import com.msku.ceng.docaudio.ui.BookCovers;
import com.msku.ceng.docaudio.ui.Messages;
import com.msku.ceng.docaudio.ui.NoteDialogs;
import com.msku.ceng.docaudio.util.Documents;
import com.msku.ceng.docaudio.util.Leitner;
import com.msku.ceng.docaudio.util.ReaderLauncher;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One book of the library: its progress, the way into the reader, its notes and its due cards. */
public class BookDetailFragment extends Fragment {

    private static final String ARG_DOC_KEY = "docKey";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** Null until it is read from the database. */
    private Book book;
    private int noteCount, dueCount;
    /** 0 while unknown, and for documents without pages. */
    private int pageCount;

    private final ActivityResultLauncher<Intent> notesLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), this::onNotesClosed);

    public static BookDetailFragment newInstance(String docKey) {
        Bundle args = new Bundle();
        args.putString(ARG_DOC_KEY, docKey);
        BookDetailFragment fragment = new BookDetailFragment();
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_book_detail, container, false);
        view.findViewById(R.id.btnDetailBack).setOnClickListener(v -> close());
        view.findViewById(R.id.btnDetailMore).setOnClickListener(this::showMenu);
        view.findViewById(R.id.btnListen).setOnClickListener(v -> {
            if (book != null) startActivity(ReaderLauncher.forBook(requireContext(), book));
        });
        view.findViewById(R.id.statNotes).setOnClickListener(v -> openNotes());
        view.findViewById(R.id.statDue).setOnClickListener(v -> practice());
        // Nothing is shown until the book is read.
        view.findViewById(R.id.detailContent).setVisibility(View.INVISIBLE);
        view.findViewById(R.id.btnDetailMore).setVisibility(View.INVISIBLE);
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    @Override
    public void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    private String docKey() {
        return requireArguments().getString(ARG_DOC_KEY, "");
    }

    private void load() {
        final Context app = requireContext().getApplicationContext();
        final String docKey = docKey();
        final boolean pagesKnown = pageCount > 0;
        executor.execute(() -> {
            AppDatabase db = AppDatabase.get(app);
            Book found = db.bookDao().find(docKey);
            List<Note> notes = db.noteDao().forDocument(docKey);
            onScreen(() -> show(found, notes));
            // The file has to be opened to count its pages, so that comes after the rest.
            if (found == null || pagesKnown || !Book.KIND_PDF.equals(found.kind)) return;
            int pages = Documents.pageCount(app, Uri.parse(docKey));
            onScreen(() -> {
                pageCount = pages;
                showKind();
            });
        });
    }

    // Runs on the main thread, and only while the screen is still there.
    private void onScreen(Runnable action) {
        Activity activity = getActivity();
        if (activity == null) return;
        activity.runOnUiThread(() -> {
            if (getView() != null) action.run();
        });
    }

    private void show(@Nullable Book found, List<Note> notes) {
        if (found == null) {
            close();
            return;
        }
        book = found;
        countNotes(notes);

        View cover = requireView().findViewById(R.id.detailCover);
        cover.setBackgroundResource(BookCovers.tone(book));
        // The same colours as in the library, with the tighter corners this screen has.
        ((GradientDrawable) cover.getBackground().mutate())
                .setCornerRadius(getResources().getDimension(R.dimen.radius_md));
        setText(R.id.detailCoverKind, BookCovers.kind(requireContext(), book));
        setText(R.id.detailInitial, BookCovers.initial(book));
        showKind();
        setText(R.id.detailTitle, book.title);
        setText(R.id.detailMeta, book.hasProgress()
                ? getString(R.string.library_continue_meta, book.sentenceIndex + 1, book.sentenceCount, book.percent())
                : getString(R.string.book_not_started));
        ((ProgressBar) requireView().findViewById(R.id.detailProgress))
                .setProgress(book.hasProgress() ? book.percent() : 0);
        setText(R.id.btnListenLabel, getString(book.hasProgress() ? R.string.library_continue : R.string.book_start));
        setText(R.id.statNotesValue, String.valueOf(noteCount));
        setText(R.id.statDueValue, String.valueOf(dueCount));

        View more = requireView().findViewById(R.id.btnDetailMore);
        more.setContentDescription(getString(R.string.library_book_options, book.title));
        // The built-in samples are always in the library, so they cannot be removed.
        more.setVisibility(book.isSample() ? View.INVISIBLE : View.VISIBLE);
        requireView().findViewById(R.id.detailContent).setVisibility(View.VISIBLE);
    }

    private void countNotes(List<Note> notes) {
        long now = System.currentTimeMillis();
        noteCount = 0;
        dueCount = 0;
        for (Note note : notes) {
            if (Note.TYPE_HIGHLIGHT.equals(note.type)) continue;
            noteCount++;
            if (note.addToPractice && Leitner.isDue(note.practiceDueAt, now)) dueCount++;
        }
    }

    // "PDF · 86 pages", or only the kind while the pages are not known.
    private void showKind() {
        String kind = BookCovers.kind(requireContext(), book);
        setText(R.id.detailKind, pageCount == 0 ? kind : getString(R.string.book_kind_pages, kind,
                getResources().getQuantityString(R.plurals.book_pages, pageCount, pageCount)));
    }

    private void openNotes() {
        if (book == null) return;
        Intent intent = new Intent(requireContext(), NotesActivity.class);
        intent.putExtra(NotesActivity.EXTRA_DOC_KEY, book.docKey);
        intent.putExtra(NotesActivity.EXTRA_DOC_TITLE, book.title);
        notesLauncher.launch(intent);
    }

    // A note was chosen in the list: open the reader at its sentence.
    private void onNotesClosed(ActivityResult result) {
        Intent data = result.getData();
        if (result.getResultCode() != Activity.RESULT_OK || data == null
                || !data.hasExtra(NotesActivity.EXTRA_OFFSET)) return;
        Intent intent = ReaderLauncher.forDocument(requireContext(), docKey());
        intent.putExtra(ReaderActivity.EXTRA_JUMP_OFFSET, data.getIntExtra(NotesActivity.EXTRA_OFFSET, 0));
        startActivity(intent);
    }

    private void practice() {
        if (book == null) return;
        if (dueCount == 0) {
            showMessage(R.string.book_nothing_due);
            return;
        }
        Intent intent = new Intent(requireContext(), PracticeActivity.class);
        intent.putExtra(PracticeActivity.EXTRA_DOC_KEY, book.docKey);
        startActivity(intent);
    }

    private void showMenu(View anchor) {
        if (book == null) return;
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(R.string.library_remove);
        menu.setOnMenuItemClickListener(item -> {
            NoteDialogs.confirmDeleteBook(requireContext(), book, noteCount, this::removeBook);
            return true;
        });
        menu.show();
    }

    // Deletes the book with its notes. The file itself is not touched, only our access to it is given up.
    private void removeBook() {
        if (getContext() == null) return;
        final Context app = requireContext().getApplicationContext();
        final String docKey = docKey();
        ReadingService.close(docKey);
        executor.execute(() -> {
            AppDatabase.get(app).deleteBook(docKey);
            try {
                app.getContentResolver().releasePersistableUriPermission(Uri.parse(docKey),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // The provider never gave lasting access, so there is nothing to release.
            }
            onScreen(() -> {
                showMessage(R.string.library_removed);
                close();
            });
        });
    }

    private void showMessage(int message) {
        Messages.show(requireActivity().findViewById(R.id.main), message,
                requireActivity().findViewById(R.id.bottomNav));
    }

    // Back to the library. In the background this has to wait: onResume finds the book gone and closes then.
    private void close() {
        if (!getParentFragmentManager().isStateSaved()) getParentFragmentManager().popBackStack();
    }

    private void setText(int viewId, String text) {
        ((TextView) requireView().findViewById(viewId)).setText(text);
    }
}
