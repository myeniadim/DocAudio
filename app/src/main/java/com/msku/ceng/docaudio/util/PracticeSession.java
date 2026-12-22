package com.msku.ceng.docaudio.util;

import androidx.lifecycle.ViewModel;

import com.msku.ceng.docaudio.data.Note;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** The cards of one practice round and how they were rated. Survives a screen rotation. */
public class PracticeSession extends ViewModel {

    /** A card that was rated in this round. */
    public static class Result {
        public final Note note;
        public final Leitner.Rating rating;

        Result(Note note, Leitner.Rating rating) {
            this.note = note;
            this.rating = rating;
        }
    }

    private List<Note> cards;
    private int position;
    private boolean answerShown;
    private final List<Result> results = new ArrayList<>();

    public boolean isStarted() {
        return cards != null;
    }

    public void start(List<Note> newCards) {
        cards = new ArrayList<>(newCards);
        position = 0;
        answerShown = false;
        results.clear();
    }

    public boolean isFinished() {
        return position >= cards.size();
    }

    public Note current() {
        return cards.get(position);
    }

    public int position() {
        return position;
    }

    public int size() {
        return cards.size();
    }

    public boolean isAnswerShown() {
        return answerShown;
    }

    public void showAnswer() {
        answerShown = true;
    }

    /** Leaves the card as it is, so it stays due. */
    public void skip() {
        next();
    }

    /**
     * Rates the current card and goes to the next one. Only a card that is due changes its box; a
     * card practised again before its day keeps its place.
     *
     * @return the card when its box and due date changed and must be saved, otherwise null
     */
    public Note rate(Leitner.Rating rating, long now, ZoneId zone) {
        Note note = current();
        boolean due = Leitner.isDue(note.practiceDueAt, now);
        if (due) {
            note.practiceBox = Leitner.nextBox(note.practiceBox, rating);
            note.practiceDueAt = Leitner.dueAt(note.practiceBox, now, zone);
        }
        results.add(new Result(note, rating));
        next();
        return due ? note : null;
    }

    public List<Result> results() {
        return results;
    }

    public List<Note> missedCards() {
        List<Note> missed = new ArrayList<>();
        for (Result result : results) {
            if (result.rating == Leitner.Rating.MISSED) missed.add(result.note);
        }
        return missed;
    }

    private void next() {
        position++;
        answerShown = false;
    }
}
