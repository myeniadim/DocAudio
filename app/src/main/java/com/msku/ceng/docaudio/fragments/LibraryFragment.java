package com.msku.ceng.docaudio.fragments;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.progressindicator.LinearProgressIndicator;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.Book;
import com.msku.ceng.docaudio.data.BookFiles;
import com.msku.ceng.docaudio.data.BookSync;
import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.data.Store;
import com.msku.ceng.docaudio.ui.BookCovers;
import com.msku.ceng.docaudio.ui.DrivePermission;
import com.msku.ceng.docaudio.ui.Messages;
import com.msku.ceng.docaudio.ui.SearchField;
import com.msku.ceng.docaudio.util.Documents;
import com.msku.ceng.docaudio.util.ReaderLauncher;
import com.msku.ceng.docaudio.util.SearchQuery;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The Library tab: continue listening, an "Add document" tile and the user's books. */
public class LibraryFragment extends Fragment {

    private static final int TYPE_CONTINUE = 0;
    private static final int TYPE_SECTION = 1;
    private static final int TYPE_ADD = 2;
    private static final int TYPE_BOOK = 3;

    /** Marks the "continue listening" card in the list. */
    private static final class ContinueItem {
        final Book book;

        ContinueItem(Book book) {
            this.book = book;
        }
    }

    /** Marks the "Add document" tile in the list. */
    private static final class AddItem { }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** Something was changed on another phone, or has just come in from the cloud. */
    private final Runnable reload = this::load;
    private final List<Book> allBooks = new ArrayList<>();
    private SearchQuery query = new SearchQuery("");
    /** What the list shows. */
    private final List<Object> items = new ArrayList<>();
    private final Map<String, Integer> noteCounts = new HashMap<>();
    private LibraryAdapter adapter;
    private View loading;

    private final DrivePermission drivePermission = new DrivePermission(this);
    private final ActivityResultLauncher<String[]> documentPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::onDocumentPicked);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_library, container, false);

        new SearchField(this, view, R.id.btnLibrarySearch, R.string.search_books_hint, typed -> {
            query = typed;
            refresh();
        });

        loading = view.findViewById(R.id.libraryLoading);
        ((TextView) loading.findViewById(R.id.loadingTitle)).setText(R.string.library_adding);
        ((TextView) loading.findViewById(R.id.loadingMessage)).setText(R.string.library_adding_text);

        RecyclerView list = view.findViewById(R.id.libraryList);
        GridLayoutManager layoutManager = new GridLayoutManager(requireContext(), 2);
        layoutManager.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                int type = adapter.getItemViewType(position);
                return type == TYPE_ADD || type == TYPE_BOOK ? 1 : 2;
            }
        });
        list.setLayoutManager(layoutManager);
        adapter = new LibraryAdapter();
        list.setAdapter(adapter);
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

    // The reader, which has its own loading screen, or Google's permission screen covers the library now.
    @Override
    public void onStop() {
        loading.setVisibility(View.GONE);
        super.onStop();
    }

    @Override
    public void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    // Reads the books and their note counts.
    private void load() {
        final Context app = requireContext().getApplicationContext();
        executor.execute(() -> {
            List<Book> books = Store.get(app).books();
            Map<String, Integer> counts = new HashMap<>();
            for (Note note : Store.get(app).notesWithText()) counts.merge(note.docKey, 1, Integer::sum);
            if (!isAdded() || getActivity() == null) return;
            requireActivity().runOnUiThread(() -> {
                if (!isAdded()) return;
                noteCounts.clear();
                noteCounts.putAll(counts);
                allBooks.clear();
                allBooks.addAll(books);
                refresh();
            });
        });
    }

    private void refresh() {
        items.clear();
        if (query.isEmpty()) addAllBooks();
        else addFoundBooks();
        adapter.notifyDataSetChanged();
    }

    private void addFoundBooks() {
        List<Book> found = new ArrayList<>();
        for (Book book : allBooks) {
            if (query.matches(book.title)) found.add(book);
        }
        items.add(getString(R.string.search_books_found, found.size()));
        items.addAll(found);
    }

    private void addAllBooks() {
        for (Book book : allBooks) {
            if (book.lastOpenedAt > 0 && book.hasProgress()) {
                items.add(new ContinueItem(book));
                break;
            }
        }
        items.add(getString(R.string.library_your_books, allBooks.size()));
        items.add(new AddItem());
        items.addAll(allBooks);
    }

    private void onDocumentPicked(@Nullable Uri uri) {
        if (uri == null) return;
        loading.setVisibility(View.VISIBLE);
        final Context app = requireContext().getApplicationContext();
        executor.execute(() -> {
            Book added = null;
            try {
                added = BookFiles.add(app, uri);
                Book known = Store.get(app).book(added.docKey);
                Store.get(app).addBook(added);
                // The user has this book already: go on where they stopped.
                if (known != null) added = known;
            } catch (IOException | RuntimeException e) {
                Log.w("Library", "Could not add " + uri, e);
            }
            final Book book = added;
            if (getActivity() == null) return;
            requireActivity().runOnUiThread(() -> {
                if (book != null) {
                    onBookAdded(book);
                } else if (getView() != null) {
                    loading.setVisibility(View.GONE);
                    Messages.show(getView(), R.string.reader_load_failed,
                            requireActivity().findViewById(R.id.bottomNav));
                }
            });
        });
    }

    // The first book is the moment to ask for Google Drive: that is where its file should go.
    private void onBookAdded(Book book) {
        if (!isAdded()) return;
        if (BookSync.hasAsked(requireContext())) {
            BookSync.sync(requireContext());
            openBook(book);
        } else {
            drivePermission.ask(granted -> openBook(book));
        }
    }

    // Opens the book, at the sentence where the reader stopped last time. Its own screen gets the file when
    // that is not on this phone.
    private void openBook(Book book) {
        if (!isAdded()) return;
        if (!book.isSample() && BookFiles.find(requireContext(), book.docKey) == null) openDetail(book);
        else startActivity(ReaderLauncher.forBook(requireContext(), book));
    }

    // Shows the book's own screen on top of the library; Back returns here.
    private void openDetail(Book book) {
        if (getParentFragmentManager().isStateSaved()) return;
        getParentFragmentManager().beginTransaction()
                .setReorderingAllowed(true)
                .replace(R.id.fragmentContainer, BookDetailFragment.newInstance(book.docKey))
                .addToBackStack(null)
                .commit();
    }

    private String notesText(Book book) {
        Integer count = noteCounts.get(book.docKey);
        int n = count == null ? 0 : count;
        return getResources().getQuantityString(R.plurals.notes_count_short, n, n);
    }

    private String metaText(Book book) {
        if (book.finished) return getString(R.string.library_meta_finished, notesText(book));
        return book.hasProgress()
                ? getString(R.string.library_meta_progress, book.percent(), notesText(book))
                : getString(R.string.library_meta_new, notesText(book));
    }

    private class LibraryAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        @Override
        public int getItemViewType(int position) {
            Object item = items.get(position);
            if (item instanceof ContinueItem) return TYPE_CONTINUE;
            if (item instanceof String) return TYPE_SECTION;
            if (item instanceof AddItem) return TYPE_ADD;
            return TYPE_BOOK;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            switch (viewType) {
                case TYPE_CONTINUE:
                    return new ContinueHolder(inflater.inflate(R.layout.item_library_continue, parent, false));
                case TYPE_SECTION:
                    return new SectionHolder(inflater.inflate(R.layout.item_library_section, parent, false));
                case TYPE_ADD:
                    return new AddHolder(inflater.inflate(R.layout.item_library_add, parent, false));
                default:
                    return new BookHolder(inflater.inflate(R.layout.item_library_book, parent, false));
            }
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Object item = items.get(position);
            if (holder instanceof ContinueHolder) {
                ((ContinueHolder) holder).bind(((ContinueItem) item).book);
            } else if (holder instanceof SectionHolder) {
                ((SectionHolder) holder).label.setText((String) item);
            } else if (holder instanceof BookHolder) {
                ((BookHolder) holder).bind((Book) item);
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }
    }

    private class ContinueHolder extends RecyclerView.ViewHolder {
        private final TextView title, meta;
        private final LinearProgressIndicator progress;

        ContinueHolder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.continueTitle);
            meta = itemView.findViewById(R.id.continueMeta);
            progress = itemView.findViewById(R.id.continueProgress);
            itemView.findViewById(R.id.continueCover).setBackgroundResource(R.drawable.bg_cover_mini);
        }

        void bind(Book book) {
            title.setText(book.title);
            meta.setText(getString(R.string.library_continue_meta, book.sentenceIndex + 1, book.sentenceCount,
                    book.percent()));
            progress.setProgress(book.percent());
            itemView.findViewById(R.id.continueCard).setOnClickListener(v -> openBook(book));
        }
    }

    private static class SectionHolder extends RecyclerView.ViewHolder {
        private final TextView label;

        SectionHolder(@NonNull View itemView) {
            super(itemView);
            label = itemView.findViewById(R.id.librarySection);
        }
    }

    private class AddHolder extends RecyclerView.ViewHolder {
        AddHolder(@NonNull View itemView) {
            super(itemView);
            itemView.findViewById(R.id.addTile).setOnClickListener(v -> documentPicker.launch(Documents.MIME_TYPES));
        }
    }

    private class BookHolder extends RecyclerView.ViewHolder {
        private final View cover;
        private final TextView kind, initial, title, meta;

        BookHolder(@NonNull View itemView) {
            super(itemView);
            cover = itemView.findViewById(R.id.bookCover);
            kind = itemView.findViewById(R.id.bookKind);
            initial = itemView.findViewById(R.id.bookInitial);
            title = itemView.findViewById(R.id.bookTitle);
            meta = itemView.findViewById(R.id.bookMeta);
        }

        void bind(Book book) {
            cover.setBackgroundResource(BookCovers.tone(book));
            kind.setText(BookCovers.kind(requireContext(), book));
            initial.setText(BookCovers.initial(book));
            title.setText(book.title);
            meta.setText(metaText(book));
            cover.setOnClickListener(v -> openDetail(book));
            title.setOnClickListener(v -> openDetail(book));
        }
    }
}
