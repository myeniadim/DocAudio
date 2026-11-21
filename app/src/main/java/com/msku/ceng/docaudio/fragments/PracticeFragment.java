package com.msku.ceng.docaudio.fragments;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.AppDatabase;
import com.msku.ceng.docaudio.data.Note;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Practice tab. Practice itself is not built yet; the tab shows how many cards the notes
 * added to the practice deck would give, and says that practice is coming.
 */
public class PracticeFragment extends Fragment {

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private TextView practiceCards, practiceBreakdown;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_practice, container, false);
        practiceCards = view.findViewById(R.id.practiceCards);
        practiceBreakdown = view.findViewById(R.id.practiceBreakdown);
        showCounts(0, 0);
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        final Context app = requireContext().getApplicationContext();
        executor.execute(() -> {
            List<Note> notes = AppDatabase.get(app).noteDao().practiceNotes();
            int words = 0;
            int questions = 0;
            for (Note note : notes) {
                if (Note.TYPE_WORD.equals(note.type)) words++;
                else if (Note.TYPE_QUESTION.equals(note.type)) questions++;
            }
            final int w = words;
            final int q = questions;
            if (getActivity() != null) {
                requireActivity().runOnUiThread(() -> {
                    if (isAdded()) showCounts(w, q);
                });
            }
        });
    }

    @Override
    public void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    private void showCounts(int words, int questions) {
        int cards = words + questions;
        practiceCards.setText(getResources().getQuantityString(R.plurals.practice_cards, cards, cards));
        practiceBreakdown.setText(getString(R.string.practice_breakdown,
                getResources().getQuantityString(R.plurals.practice_words, words, words),
                getResources().getQuantityString(R.plurals.practice_questions, questions, questions)));
    }
}
