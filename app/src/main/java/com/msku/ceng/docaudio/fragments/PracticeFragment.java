package com.msku.ceng.docaudio.fragments;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.activities.PracticeActivity;
import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.data.Store;
import com.msku.ceng.docaudio.util.Leitner;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Practice tab. It shows how many cards are due and starts a round with the words, the
 * questions or both. When nothing is due it says when the next cards come back.
 */
public class PracticeFragment extends Fragment {

    private static final String STATE_TYPE = "type";
    /** How many "Tomorrow · 2 cards" lines are shown at most. */
    private static final int MAX_UPCOMING = 3;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** Something was changed on another phone, or has just come in from the cloud. */
    private final Runnable reload = this::load;
    /** Note.TYPE_WORD, Note.TYPE_QUESTION, or null for everything that is due. */
    private String selectedType;
    private int dueWords, dueQuestions;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_practice, container, false);
        if (savedInstanceState != null) selectedType = savedInstanceState.getString(STATE_TYPE);
        view.findViewById(R.id.optionWords).setOnClickListener(v -> select(Note.TYPE_WORD));
        view.findViewById(R.id.optionQuestions).setOnClickListener(v -> select(Note.TYPE_QUESTION));
        view.findViewById(R.id.optionAll).setOnClickListener(v -> select(null));
        view.findViewById(R.id.btnStart).setOnClickListener(v -> startPractice(false));
        view.findViewById(R.id.btnPracticeAnyway).setOnClickListener(v -> startPractice(true));
        // Nothing is shown until the cards are read.
        show(view.findViewById(R.id.btnStartWrap), false);
        return view;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_TYPE, selectedType);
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

    private void load() {
        final Context app = requireContext().getApplicationContext();
        executor.execute(() -> {
            List<Note> cards = Store.get(app).practiceNotes();
            if (getActivity() != null) {
                requireActivity().runOnUiThread(() -> {
                    if (isAdded() && getView() != null) showCards(cards);
                });
            }
        });
    }

    @Override
    public void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    private void startPractice(boolean allCards) {
        Intent intent = new Intent(requireContext(), PracticeActivity.class);
        intent.putExtra(PracticeActivity.EXTRA_ALL_CARDS, allCards);
        if (!allCards) intent.putExtra(PracticeActivity.EXTRA_TYPE, selectedType);
        startActivity(intent);
    }

    private void showCards(List<Note> cards) {
        long now = System.currentTimeMillis();
        dueWords = 0;
        dueQuestions = 0;
        // Days until the cards come back, and how many come back on that day.
        Map<Integer, Integer> upcoming = new TreeMap<>();
        for (Note note : cards) {
            if (!Leitner.isDue(note.practiceDueAt, now)) {
                upcoming.merge(Leitner.daysUntil(note.practiceDueAt, now, ZoneId.systemDefault()), 1, Integer::sum);
            } else if (Note.TYPE_WORD.equals(note.type)) {
                dueWords++;
            } else {
                dueQuestions++;
            }
        }
        int due = dueWords + dueQuestions;
        View view = requireView();
        show(view.findViewById(R.id.practiceChoose), due > 0);
        show(view.findViewById(R.id.btnStartWrap), due > 0);
        show(view.findViewById(R.id.practiceMessage), due == 0);
        show(view.findViewById(R.id.btnPracticeAnyway), due == 0 && !cards.isEmpty());

        if (due > 0) {
            setText(R.id.practiceCards, quantity(R.plurals.practice_cards, due));
            setText(R.id.practiceBreakdown, getString(R.string.practice_breakdown,
                    quantity(R.plurals.practice_words, dueWords),
                    quantity(R.plurals.practice_questions, dueQuestions)));
            // A kind without due cards cannot stay selected.
            select(countOf(selectedType) > 0 ? selectedType : null);
        } else {
            showMessage(upcoming);
        }
    }

    private void showMessage(Map<Integer, Integer> upcoming) {
        boolean noCards = upcoming.isEmpty();
        ((ImageView) requireView().findViewById(R.id.messageIcon))
                .setImageResource(noCards ? R.drawable.ic_layers : R.drawable.ic_check);
        setText(R.id.messageTitle, getString(noCards ? R.string.practice_empty_title : R.string.practice_done_title));
        ViewGroup lines = requireView().findViewById(R.id.upcoming);
        lines.removeAllViews();
        if (noCards) {
            setText(R.id.messageBody, getString(R.string.practice_empty_body));
            return;
        }
        setText(R.id.messageBody, quantity(R.plurals.practice_done_body, upcoming.keySet().iterator().next()));
        for (Map.Entry<Integer, Integer> day : upcoming.entrySet()) {
            if (lines.getChildCount() == MAX_UPCOMING) break;
            TextView line = (TextView) getLayoutInflater().inflate(R.layout.item_practice_upcoming, lines, false);
            line.setText(getString(R.string.practice_upcoming,
                    quantity(R.plurals.practice_upcoming_day, day.getKey()),
                    quantity(R.plurals.practice_cards, day.getValue())));
            lines.addView(line);
        }
    }

    private int countOf(@Nullable String type) {
        if (type == null) return dueWords + dueQuestions;
        return Note.TYPE_WORD.equals(type) ? dueWords : dueQuestions;
    }

    private void select(@Nullable String type) {
        selectedType = type;
        styleOption(R.id.optionWords, R.id.optionWordsCard, R.id.optionWordsCount, R.id.optionWordsRadio,
                Note.TYPE_WORD);
        styleOption(R.id.optionQuestions, R.id.optionQuestionsCard, R.id.optionQuestionsCount,
                R.id.optionQuestionsRadio, Note.TYPE_QUESTION);
        styleOption(R.id.optionAll, R.id.optionAllCard, R.id.optionAllCount, R.id.optionAllRadio, null);
        setText(R.id.btnStart, quantity(R.plurals.practice_start, countOf(type)));
    }

    // The selected option gets the ink border and the offset shadow. One without due cards is disabled.
    private void styleOption(int option, int card, int count, int radio, @Nullable String type) {
        View view = requireView();
        boolean selected = type == null ? selectedType == null : type.equals(selectedType);
        int cards = countOf(type);
        View optionView = view.findViewById(option);
        optionView.setBackgroundResource(selected ? R.drawable.bg_offset_shadow : 0);
        optionView.setEnabled(cards > 0);
        optionView.setSelected(selected);
        optionView.setAlpha(cards > 0 ? 1f : 0.4f);
        view.findViewById(card).setBackgroundResource(selected ? R.drawable.bg_card_white : R.drawable.bg_option);
        setText(count, String.valueOf(cards));
        ((ImageView) view.findViewById(radio))
                .setImageResource(selected ? R.drawable.ic_radio_on : R.drawable.ic_radio_off);
    }

    private String quantity(int plural, int count) {
        return getResources().getQuantityString(plural, count, count);
    }

    private void setText(int viewId, String text) {
        ((TextView) requireView().findViewById(viewId)).setText(text);
    }

    private static void show(View view, boolean visible) {
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
    }
}
