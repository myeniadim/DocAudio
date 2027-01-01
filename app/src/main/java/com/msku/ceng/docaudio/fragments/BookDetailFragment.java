package com.msku.ceng.docaudio.fragments;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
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
import com.msku.ceng.docaudio.activities.MindMapActivity;
import com.msku.ceng.docaudio.activities.NotesActivity;
import com.msku.ceng.docaudio.activities.PracticeActivity;
import com.msku.ceng.docaudio.activities.ReaderActivity;
import com.msku.ceng.docaudio.data.Book;
import com.msku.ceng.docaudio.data.BookFiles;
import com.msku.ceng.docaudio.data.BookSync;
import com.msku.ceng.docaudio.data.Chapter;
import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.data.Store;
import com.msku.ceng.docaudio.playback.ReadingService;
import com.msku.ceng.docaudio.ui.BookCovers;
import com.msku.ceng.docaudio.ui.ChapterRow;
import com.msku.ceng.docaudio.ui.DrivePermission;
import com.msku.ceng.docaudio.ui.Messages;
import com.msku.ceng.docaudio.ui.NoteDialogs;
import com.msku.ceng.docaudio.util.Documents;
import com.msku.ceng.docaudio.util.Leitner;
import com.msku.ceng.docaudio.util.ReaderLauncher;
import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One book of the library: its progress, the way into the reader, its notes and its due cards. */
public class BookDetailFragment extends Fragment {

    private static final String ARG_DOC_KEY = "docKey";

    /** How many chapters are listed here; the sheet shows all of them. */
    private static final int CHAPTERS_SHOWN = 4;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** Something was changed on another phone, or has just come in from the cloud. */
    private final Runnable reload = this::load;
    /** The file is on its way to or from Google Drive. */
    private final Runnable syncChanged = this::showFile;
    /** Null until it is read from the database. */
    private Book book;
    private int noteCount, dueCount;
    private List<Chapter> chapters = Collections.emptyList();
    /** 0 while unknown, and for documents without pages. */
    private int pageCount;

    private final DrivePermission drivePermission = new DrivePermission(this);
    private final ActivityResultLauncher<Intent> notesLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), this::onNotesClosed);
    private final ActivityResultLauncher<String[]> filePicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::onFilePicked);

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
        view.findViewById(R.id.btnChooseFile).setOnClickListener(v -> filePicker.launch(Documents.MIME_TYPES));
        view.findViewById(R.id.btnTryAgain).setOnClickListener(v -> drivePermission.ask(granted -> download()));
        view.findViewById(R.id.btnSaveToDrive).setOnClickListener(v -> saveToDrive());
        view.findViewById(R.id.statNotes).setOnClickListener(v -> openNotes(NotesActivity.class));
        view.findViewById(R.id.btnMindMap).setOnClickListener(v -> openNotes(MindMapActivity.class));
        view.findViewById(R.id.statDue).setOnClickListener(v -> practice());
        view.findViewById(R.id.statChapters).setOnClickListener(v -> showContents());
        view.findViewById(R.id.btnAllChapters).setOnClickListener(v -> showContents());
        getChildFragmentManager().setFragmentResultListener(ContentsSheet.REQUEST, getViewLifecycleOwner(),
                (request, result) -> openChapter(result.getInt(ContentsSheet.RESULT_INDEX)));
        // Nothing is shown until the book is read.
        view.findViewById(R.id.detailContent).setVisibility(View.INVISIBLE);
        view.findViewById(R.id.btnDetailMore).setVisibility(View.INVISIBLE);
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        Store.observe(reload);
        BookSync.observe(syncChanged);
        load();
    }

    @Override
    public void onPause() {
        Store.stopObserving(reload);
        BookSync.stopObserving(syncChanged);
        super.onPause();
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
            Store store = Store.get(app);
            Book found = store.book(docKey);
            List<Note> notes = store.notes(docKey);
            int ideas = store.ideas(docKey).size();
            File file = BookFiles.find(app, docKey);
            onScreen(() -> {
                show(found, notes);
                setText(R.id.mindMapCount, ideas == 0 ? getString(R.string.map_start)
                        : getResources().getQuantityString(R.plurals.map_ideas, ideas, ideas));
            });
            // The file has to be opened to count its pages, so that comes after the rest.
            if (found == null || file == null || pagesKnown || !Book.KIND_PDF.equals(found.kind)) return;
            int pages = Documents.pageCount(file);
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
        chapters = found.chapters;
        showFile();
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
        setText(R.id.detailMeta, metaText());
        ((ProgressBar) requireView().findViewById(R.id.detailProgress))
                .setProgress(book.finished || book.hasProgress() ? book.percent() : 0);
        setText(R.id.btnListenLabel, getString(book.hasProgress() ? R.string.library_continue : R.string.book_start));
        setText(R.id.statNotesValue, String.valueOf(noteCount));
        setText(R.id.statDueValue, String.valueOf(dueCount));
        showChapters();

        View more = requireView().findViewById(R.id.btnDetailMore);
        more.setContentDescription(getString(R.string.library_book_options, book.title));
        // The built-in samples are always in the library, so they cannot be removed.
        more.setVisibility(book.isSample() ? View.INVISIBLE : View.VISIBLE);
        requireView().findViewById(R.id.detailContent).setVisibility(View.VISIBLE);
    }

    // Without its file a book cannot be read, but its notes and mind map still open.
    private void showFile() {
        if (book == null || getView() == null) return;
        BookSync.State state = BookSync.stateOf(requireContext(), book);
        if (state == BookSync.State.NOT_HERE) {
            // Calls this again, with the download on its way.
            download();
            return;
        }
        boolean downloading = state == BookSync.State.DOWNLOADING;
        boolean failed = state == BookSync.State.FAILED;
        boolean missing = state == BookSync.State.MISSING;
        setVisible(R.id.listenBox, !downloading && !failed && !missing);
        setVisible(R.id.fileComing, downloading);
        setVisible(R.id.fileMissing, failed || missing);
        setVisible(R.id.btnTryAgainBox, failed);
        TextView choose = requireView().findViewById(R.id.btnChooseFile);
        choose.setBackgroundResource(missing ? R.drawable.bg_primary_button : R.drawable.bg_input);
        setVisible(R.id.onlyHere, state == BookSync.State.ONLY_HERE);
        ((ProgressBar) requireView().findViewById(R.id.fileProgress)).setProgress(BookSync.percentOf(book.docKey));
        setText(R.id.fileMissingTitle, getString(failed ? R.string.book_download_failed : R.string.book_file_missing));
        setText(R.id.fileMissingText, getString(failed ? R.string.book_download_failed_text
                : R.string.book_file_missing_text));
    }

    private void download() {
        if (book != null && getContext() != null) BookSync.download(requireContext(), book);
    }

    // The upload starts by itself once there is access, see DrivePermission.
    private void saveToDrive() {
        drivePermission.ask(granted ->
                showMessage(granted ? R.string.book_saving : R.string.book_not_saved));
    }

    private void setVisible(int viewId, boolean visible) {
        requireView().findViewById(viewId).setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private String metaText() {
        if (book.finished) return getString(R.string.reader_finished);
        if (!book.hasProgress()) return getString(R.string.book_not_started);
        int chapter = currentChapter();
        return chapter >= 0
                ? getString(R.string.book_chapter_meta, chapter + 1, chapters.size(), book.percent())
                : getString(R.string.library_continue_meta, book.sentenceIndex + 1, book.sentenceCount, book.percent());
    }

    // The chapter the reader stopped in, or -1.
    private int currentChapter() {
        return book.hasProgress() ? Chapter.indexAt(chapters, book.sentenceIndex) : -1;
    }

    private void showChapters() {
        int visibility = chapters.isEmpty() ? View.GONE : View.VISIBLE;
        requireView().findViewById(R.id.statChaptersBox).setVisibility(visibility);
        requireView().findViewById(R.id.chaptersSection).setVisibility(visibility);
        setText(R.id.statChaptersValue, String.valueOf(chapters.size()));
        setText(R.id.btnAllChapters, getString(R.string.book_all_chapters, chapters.size()));
        requireView().findViewById(R.id.btnAllChapters)
                .setVisibility(chapters.size() > CHAPTERS_SHOWN ? View.VISIBLE : View.GONE);

        ViewGroup list = requireView().findViewById(R.id.chapterList);
        list.removeAllViews();
        int current = currentChapter();
        // Two chapters before the current one, unless the book starts or ends there.
        int first = Math.max(0, Math.min(current - 2, chapters.size() - CHAPTERS_SHOWN));
        for (int i = first; i < Math.min(chapters.size(), first + CHAPTERS_SHOWN); i++) {
            final int index = i;
            View row = getLayoutInflater().inflate(R.layout.item_chapter, list, false);
            ChapterRow.bind(row, i, chapters.get(i).title, i == current);
            row.setBackgroundResource(i == current ? R.drawable.bg_chapter_current : R.drawable.bg_choice);
            row.findViewById(R.id.chapterPage).setVisibility(View.GONE);
            row.findViewById(R.id.chapterChevron).setVisibility(View.VISIBLE);
            row.setOnClickListener(v -> openChapter(index));
            list.addView(row);
        }
    }

    // Without the file there is no text to open, so this says so instead.
    private boolean hasFile() {
        if (Book.isSample(docKey()) || BookFiles.find(requireContext(), docKey()) != null) return true;
        showMessage(R.string.book_not_here);
        return false;
    }

    private void showContents() {
        if (chapters.isEmpty() || getChildFragmentManager().isStateSaved()
                || getChildFragmentManager().findFragmentByTag("contents") != null) return;
        ContentsSheet.newInstance(chapters, currentChapter()).show(getChildFragmentManager(), "contents");
    }

    private void openChapter(int index) {
        if (index < chapters.size() && hasFile()) {
            startActivity(ReaderLauncher.forChapter(requireContext(), docKey(), chapters.get(index)));
        }
    }

    // The file was missing and the user has chosen one. Only the same file will do: the notes are stored by
    // their place in its text.
    private void onFilePicked(@Nullable Uri uri) {
        if (uri == null) return;
        final Context app = requireContext().getApplicationContext();
        executor.execute(() -> {
            String chosen = null;
            try {
                chosen = BookFiles.add(app, uri).docKey;
            } catch (IOException | RuntimeException e) {
                Log.w("BookDetail", "Could not read " + uri, e);
            }
            final boolean failed = chosen == null;
            final boolean same = docKey().equals(chosen);
            // A different file is only kept when it belongs to another book of the library.
            if (!failed && !same && Store.get(app).book(chosen) == null) BookFiles.delete(app, chosen);
            onScreen(() -> {
                if (same) BookSync.sync(app);
                else showMessage(failed ? R.string.reader_load_failed : R.string.book_other_file);
                load();
            });
        });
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

    // The notes list and the mind map take the same extras and give the same result.
    private void openNotes(Class<? extends Activity> screen) {
        if (book == null) return;
        Intent intent = new Intent(requireContext(), screen);
        intent.putExtra(NotesActivity.EXTRA_DOC_KEY, book.docKey);
        intent.putExtra(NotesActivity.EXTRA_DOC_TITLE, book.title);
        notesLauncher.launch(intent);
    }

    // A note or an idea was chosen: open the reader at its sentence.
    private void onNotesClosed(ActivityResult result) {
        Intent data = result.getData();
        if (result.getResultCode() != Activity.RESULT_OK || data == null
                || !data.hasExtra(NotesActivity.EXTRA_OFFSET) || !hasFile()) return;
        Intent intent = ReaderLauncher.forDocument(requireContext(), docKey());
        intent.putExtra(ReaderActivity.EXTRA_JUMP_OFFSET, data.getIntExtra(NotesActivity.EXTRA_OFFSET, 0));
        intent.putExtra(ReaderActivity.EXTRA_PLAY, data.getBooleanExtra(ReaderActivity.EXTRA_PLAY, false));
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

    // Deletes the book with its notes and our copies of the file, here and in Google Drive. The file the user has picked is not touched.
    private void removeBook() {
        if (getContext() == null) return;
        final Context app = requireContext().getApplicationContext();
        final String docKey = docKey();
        ReadingService.close(docKey);
        executor.execute(() -> {
            Book removed = Store.get(app).book(docKey);
            Store.get(app).deleteBook(docKey);
            if (removed != null) BookSync.delete(app, removed);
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
