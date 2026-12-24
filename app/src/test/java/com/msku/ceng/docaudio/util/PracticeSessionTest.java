package com.msku.ceng.docaudio.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.util.Leitner.Rating;

import org.junit.Test;

import java.time.ZoneId;
import java.util.Arrays;

public class PracticeSessionTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Istanbul");
    private static final long NOW = 1_797_950_000_000L;

    private static Note card(int box, long dueAt) {
        Note note = new Note();
        note.type = Note.TYPE_WORD;
        note.practiceBox = box;
        note.practiceDueAt = dueAt;
        return note;
    }

    private static PracticeSession sessionOf(Note... cards) {
        PracticeSession session = new PracticeSession();
        session.start(Arrays.asList(cards));
        return session;
    }

    @Test
    public void ratingADueCard_movesItAndReturnsItToBeSaved() {
        Note note = card(1, 0);
        assertNotNull(sessionOf(note).rate(Rating.GOT_IT, NOW, ZONE));
        assertEquals(2, note.practiceBox);
        assertEquals(3, Leitner.daysUntil(note.practiceDueAt, NOW, ZONE));
    }

    @Test
    public void ratingACardBeforeItsDay_changesNothing() {
        long due = Leitner.dueAt(2, NOW, ZONE);
        Note note = card(2, due);
        assertNull(sessionOf(note).rate(Rating.MISSED, NOW, ZONE));
        assertEquals(2, note.practiceBox);
        assertEquals(due, note.practiceDueAt);
    }

    @Test
    public void skippedCard_staysDueAndIsNotInTheResults() {
        Note note = card(1, 0);
        PracticeSession session = sessionOf(note);
        session.skip();
        assertTrue(session.isFinished());
        assertTrue(session.results().isEmpty());
        assertTrue(Leitner.isDue(note.practiceDueAt, NOW));
    }

    @Test
    public void nextCard_startsWithItsAnswerHidden() {
        PracticeSession session = sessionOf(card(1, 0), card(1, 0));
        session.showAnswer();
        session.rate(Rating.ALMOST, NOW, ZONE);
        assertFalse(session.isAnswerShown());
        assertEquals(1, session.position());
    }

    @Test
    public void missedCards_canBePractisedAgain() {
        Note missed = card(3, 0);
        PracticeSession session = sessionOf(card(1, 0), missed);
        session.rate(Rating.GOT_IT, NOW, ZONE);
        session.rate(Rating.MISSED, NOW, ZONE);
        assertEquals(1, missed.practiceBox);

        session.start(session.missedCards());
        assertEquals(1, session.size());
        assertEquals(missed, session.current());
        assertTrue(session.results().isEmpty());
    }
}
