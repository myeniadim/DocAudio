package com.msku.ceng.docaudio.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.msku.ceng.docaudio.util.Leitner.Rating;

import org.junit.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;

public class LeitnerTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Istanbul");

    private static long at(int day, int hour, int minute) {
        return LocalDateTime.of(2026, 12, day, hour, minute).atZone(ZONE).toInstant().toEpochMilli();
    }

    @Test
    public void gotIt_movesOneBoxUp_andStaysInTheLastBox() {
        assertEquals(2, Leitner.nextBox(1, Rating.GOT_IT));
        assertEquals(3, Leitner.nextBox(2, Rating.GOT_IT));
        assertEquals(3, Leitner.nextBox(3, Rating.GOT_IT));
    }

    @Test
    public void almost_keepsTheBox() {
        for (int box = 1; box <= 3; box++) assertEquals(box, Leitner.nextBox(box, Rating.ALMOST));
    }

    @Test
    public void missed_goesBackToTheFirstBox() {
        for (int box = 1; box <= 3; box++) assertEquals(1, Leitner.nextBox(box, Rating.MISSED));
    }

    @Test
    public void boxes_waitOneThreeAndSevenDays() {
        assertEquals(1, Leitner.daysFor(1));
        assertEquals(3, Leitner.daysFor(2));
        assertEquals(7, Leitner.daysFor(3));
    }

    @Test
    public void newCard_isDueAtOnce() {
        assertTrue(Leitner.isDue(0, at(22, 12, 0)));
    }

    @Test
    public void cardRatedLateAtNight_isDueFromTheStartOfTheNextDay() {
        long due = Leitner.dueAt(1, at(22, 23, 50), ZONE);
        assertEquals(at(23, 0, 0), due);
        assertFalse(Leitner.isDue(due, at(22, 23, 59)));
        assertTrue(Leitner.isDue(due, at(23, 0, 0)));
    }

    @Test
    public void daysUntil_countsCalendarDays() {
        long now = at(22, 18, 0);
        assertEquals(1, Leitner.daysUntil(Leitner.dueAt(1, now, ZONE), now, ZONE));
        assertEquals(3, Leitner.daysUntil(Leitner.dueAt(2, now, ZONE), now, ZONE));
        assertEquals(7, Leitner.daysUntil(Leitner.dueAt(3, now, ZONE), now, ZONE));
        assertEquals(0, Leitner.daysUntil(0, now, ZONE));
    }
}
