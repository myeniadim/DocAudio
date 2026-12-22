package com.msku.ceng.docaudio.util;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * The Leitner system with three boxes. A card in box 1 comes back after 1 day, in box 2 after 3
 * days and in box 3 after 7 days. A card moves up when it is known and back to box 1 when it is missed.
 */
public final class Leitner {

    public enum Rating { MISSED, ALMOST, GOT_IT }

    public static final int FIRST_BOX = 1;
    public static final int LAST_BOX = 3;
    private static final int[] DAYS = {1, 3, 7};

    private Leitner() { }

    /** The box a card goes to after it is rated. */
    public static int nextBox(int box, Rating rating) {
        switch (rating) {
            case MISSED: return FIRST_BOX;
            case GOT_IT: return Math.min(clamp(box) + 1, LAST_BOX);
            default: return clamp(box);
        }
    }

    /** How many days a card in this box waits before it is due again. */
    public static int daysFor(int box) {
        return DAYS[clamp(box) - 1];
    }

    /** When a card put in this box now is due: at the start of the day, so the hour does not matter. */
    public static long dueAt(int box, long now, ZoneId zone) {
        return dayOf(now, zone).plusDays(daysFor(box)).atStartOfDay(zone).toInstant().toEpochMilli();
    }

    public static boolean isDue(long dueAt, long now) {
        return dueAt <= now;
    }

    /** Calendar days from now until the card is due, 0 when it is due already. */
    public static int daysUntil(long dueAt, long now, ZoneId zone) {
        if (isDue(dueAt, now)) return 0;
        return (int) ChronoUnit.DAYS.between(dayOf(now, zone), dayOf(dueAt, zone));
    }

    private static LocalDate dayOf(long time, ZoneId zone) {
        return Instant.ofEpochMilli(time).atZone(zone).toLocalDate();
    }

    private static int clamp(int box) {
        return Math.max(FIRST_BOX, Math.min(box, LAST_BOX));
    }
}
