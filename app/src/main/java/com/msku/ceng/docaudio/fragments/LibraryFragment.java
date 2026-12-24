package com.msku.ceng.docaudio.fragments;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.PopupMenu;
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
import com.msku.ceng.docaudio.activities.ReaderActivity;
import com.msku.ceng.docaudio.data.AppDatabase;
import com.msku.ceng.docaudio.data.Book;
import com.msku.ceng.docaudio.data.DocCount;
import com.msku.ceng.docaudio.playback.ReadingService;
import com.msku.ceng.docaudio.ui.Messages;
import com.msku.ceng.docaudio.ui.NoteDialogs;
import com.msku.ceng.docaudio.util.Documents;
import com.msku.ceng.docaudio.util.ReaderLauncher;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The Library tab: continue listening, an "Add document" tile and the user's books. */
public class LibraryFragment extends Fragment {

    private static final String[] SUPPORTED_MIME_TYPES = {"application/pdf", "text/plain"};
    private static final int[] TONES = {R.drawable.bg_card_brand, R.drawable.bg_card_text,
            R.drawable.bg_card_word, R.drawable.bg_card_question, R.drawable.bg_card_sand};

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
    private final List<Object> items = new ArrayList<>();
    private final Map<String, Integer> noteCounts = new HashMap<>();
    private LibraryAdapter adapter;

    private final ActivityResultLauncher<String[]> documentPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::onDocumentPicked);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_library, container, false);

        view.findViewById(R.id.btnLibraryAdd).setOnClickListener(v -> documentPicker.launch(SUPPORTED_MIME_TYPES));
        view.findViewById(R.id.btnLibrarySearch).setOnClickListener(v ->
                Messages.show(view, R.string.search_soon, requireActivity().findViewById(R.id.bottomNav)));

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
        load();
    }

    @Override
    public void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    // Adds the two built-in samples the first time, then reads the books and their note counts.
    private void load() {
        final Context app = requireContext().getApplicationContext();
        executor.execute(() -> {
            AppDatabase db = AppDatabase.get(app);
            long now = System.currentTimeMillis();
            db.bookDao().insertIfMissing(sample("sample-tr", app.getString(R.string.library_sample_turkish), now));
            db.bookDao().insertIfMissing(sample("sample-en", app.getString(R.string.library_sample_english), now));
            List<Book> books = db.bookDao().all();
            Map<String, Integer> counts = new HashMap<>();
            for (DocCount count : db.noteDao().countsPerDocument()) {
                counts.put(count.docKey, count.count);
            }
            if (!isAdded() || getActivity() == null) return;
            requireActivity().runOnUiThread(() -> {
                if (!isAdded()) return;
                noteCounts.clear();
                noteCounts.putAll(counts);
                show(books);
            });
        });
    }

    private static Book sample(String docKey, String title, long now) {
        Book book = new Book();
        book.docKey = docKey;
        book.title = title;
        book.kind = Book.KIND_SAMPLE;
        book.addedAt = now;
        return book;
    }

    private void show(List<Book> books) {
        items.clear();
        for (Book book : books) {
            if (book.lastOpenedAt > 0 && book.hasProgress()) {
                items.add(new ContinueItem(book));
                break;
            }
        }
        items.add(getString(R.string.library_your_books, books.size()));
        items.add(new AddItem());
        items.addAll(books);
        adapter.notifyDataSetChanged();
    }

    private void onDocumentPicked(@Nullable Uri uri) {
        if (uri == null) return;
        // Keep access to the file, so the book can be opened again from the library.
        try {
            requireContext().getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException ignored) {
            // Some providers do not allow it; the book still opens now.
        }
        final Context app = requireContext().getApplicationContext();
        final Book book = new Book();
        book.docKey = uri.toString();
        book.title = Documents.displayName(app, uri, app.getString(R.string.library_untitled));
        book.kind = Documents.kindOf(app, uri);
        book.addedAt = System.currentTimeMillis();
        book.lastOpenedAt = book.addedAt;
        executor.execute(() -> {
            AppDatabase.get(app).bookDao().insertIfMissing(book);
            AppDatabase.get(app).bookDao().touch(book.docKey, System.currentTimeMillis());
            if (getActivity() != null) getActivity().runOnUiThread(() -> openBook(book));
        });
    }

    // Opens the book, at the sentence where the reader stopped last time.
    private void openBook(Book book) {
        if (!isAdded()) return;
        Intent intent = ReaderLauncher.forDocument(requireContext(), book.docKey);
        if (book.hasProgress()) {
            intent.putExtra(ReaderActivity.EXTRA_RESUME_SENTENCE, book.sentenceIndex);
        }
        startActivity(intent);
    }

    private void showBookMenu(View anchor, Book book) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        menu.getMenu().add(R.string.library_remove);
        menu.setOnMenuItemClickListener(item -> {
            Integer count = noteCounts.get(book.docKey);
            NoteDialogs.confirmDeleteBook(requireContext(), book, count == null ? 0 : count, () -> removeBook(book));
            return true;
        });
        menu.show();
    }

    // Deletes the book with its notes. The file itself is not touched, only our access to it is given up.
    private void removeBook(Book book) {
        final Context app = requireContext().getApplicationContext();
        ReadingService.close(book.docKey);
        executor.execute(() -> {
            AppDatabase.get(app).deleteBook(book.docKey);
            try {
                app.getContentResolver().releasePersistableUriPermission(Uri.parse(book.docKey),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // The provider never gave lasting access, so there is nothing to release.
            }
            if (getActivity() == null) return;
            requireActivity().runOnUiThread(() -> {
                if (!isAdded() || getView() == null) return;
                load();
                Messages.show(requireView(), R.string.library_removed, requireActivity().findViewById(R.id.bottomNav));
            });
        });
    }

    private int toneOf(Book book) {
        return TONES[Math.abs(book.docKey.hashCode()) % TONES.length];
    }

    private String notesText(Book book) {
        Integer count = noteCounts.get(book.docKey);
        int n = count == null ? 0 : count;
        return getResources().getQuantityString(R.plurals.notes_count_short, n, n);
    }

    private String metaText(Book book) {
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
            itemView.findViewById(R.id.addTile).setOnClickListener(v -> documentPicker.launch(SUPPORTED_MIME_TYPES));
        }
    }

    private class BookHolder extends RecyclerView.ViewHolder {
        private final View cover, more;
        private final TextView kind, initial, title, meta;

        BookHolder(@NonNull View itemView) {
            super(itemView);
            cover = itemView.findViewById(R.id.bookCover);
            more = itemView.findViewById(R.id.bookMore);
            kind = itemView.findViewById(R.id.bookKind);
            initial = itemView.findViewById(R.id.bookInitial);
            title = itemView.findViewById(R.id.bookTitle);
            meta = itemView.findViewById(R.id.bookMeta);
        }

        void bind(Book book) {
            String name = book.title == null ? "" : book.title;
            cover.setBackgroundResource(toneOf(book));
            kind.setText(book.isSample() ? getString(R.string.library_kind_sample) : book.kind);
            initial.setText(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase());
            title.setText(name);
            meta.setText(metaText(book));
            cover.setOnClickListener(v -> openBook(book));
            title.setOnClickListener(v -> openBook(book));
            // The built-in samples are always in the library, so they cannot be removed.
            more.setVisibility(book.isSample() ? View.GONE : View.VISIBLE);
            more.setContentDescription(getString(R.string.library_book_options, name));
            more.setOnClickListener(v -> showBookMenu(v, book));
        }
    }
}
