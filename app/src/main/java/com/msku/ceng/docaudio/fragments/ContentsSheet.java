package com.msku.ceng.docaudio.fragments;

import android.app.Dialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.Chapter;
import com.msku.ceng.docaudio.ui.ChapterRow;

import java.util.List;

/** Bottom sheet with the chapters of a book. The chosen one comes back as the fragment result {@link #REQUEST}. */
public class ContentsSheet extends BottomSheetDialogFragment {

    public static final String REQUEST = "contents";
    /** Place of the chosen chapter in the list. */
    public static final String RESULT_INDEX = "index";

    private static final String ARG_TITLES = "titles";
    private static final String ARG_PAGES = "pages";
    private static final String ARG_CURRENT = "current";

    /** @param current the chapter that is being read, or -1 */
    public static ContentsSheet newInstance(List<Chapter> chapters, int current) {
        String[] titles = new String[chapters.size()];
        int[] pages = new int[chapters.size()];
        for (int i = 0; i < titles.length; i++) {
            titles[i] = chapters.get(i).title;
            pages[i] = chapters.get(i).page;
        }
        Bundle args = new Bundle();
        args.putStringArray(ARG_TITLES, titles);
        args.putIntArray(ARG_PAGES, pages);
        args.putInt(ARG_CURRENT, current);
        ContentsSheet sheet = new ContentsSheet();
        sheet.setArguments(args);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.sheet_contents, container, false);
        view.findViewById(R.id.contentsClose).setOnClickListener(v -> dismiss());
        RecyclerView list = view.findViewById(R.id.contentsList);
        LinearLayoutManager layoutManager = new LinearLayoutManager(requireContext());
        list.setLayoutManager(layoutManager);
        list.setAdapter(new ChapterAdapter());
        // One chapter before the current one stays in sight.
        layoutManager.scrollToPosition(Math.max(0, requireArguments().getInt(ARG_CURRENT) - 1));
        return view;
    }

    private void choose(int index) {
        Bundle result = new Bundle();
        result.putInt(RESULT_INDEX, index);
        getParentFragmentManager().setFragmentResult(REQUEST, result);
        dismiss();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = (BottomSheetDialog) super.onCreateDialog(savedInstanceState);
        dialog.getWindow().setDimAmount(0.32f);
        // Set before the sheet is laid out: a long list would end up at the top of the screen otherwise.
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        // A long list leaves some of the screen behind it in sight.
        behavior.setMaxHeight(Math.round(getResources().getDisplayMetrics().heightPixels * 0.85f));
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.setOnShowListener(d -> {
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) sheet.setBackgroundResource(R.drawable.bg_sheet);
        });
        return dialog;
    }

    private class ChapterAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

        private final String[] titles = requireArguments().getStringArray(ARG_TITLES);
        private final int[] pages = requireArguments().getIntArray(ARG_PAGES);
        private final int current = requireArguments().getInt(ARG_CURRENT);

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View row = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_chapter, parent, false);
            return new RecyclerView.ViewHolder(row) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            View row = holder.itemView;
            ChapterRow.bind(row, position, titles[position], position == current);
            row.setBackgroundResource(position == current ? R.drawable.bg_chapter_current_shadow : R.drawable.bg_choice);
            TextView page = row.findViewById(R.id.chapterPage);
            page.setVisibility(pages[position] > 0 ? View.VISIBLE : View.GONE);
            page.setText(getString(R.string.contents_page, pages[position]));
            row.setOnClickListener(v -> choose(position));
        }

        @Override
        public int getItemCount() {
            return titles.length;
        }
    }
}
