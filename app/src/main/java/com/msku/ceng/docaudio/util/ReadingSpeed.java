package com.msku.ceng.docaudio.util;

import android.content.Context;
import android.content.SharedPreferences;

/** How fast documents are read aloud, in percent of the normal speed. One setting for every book. */
public final class ReadingSpeed {

    public static final int MIN = 50;
    public static final int MAX = 200;
    public static final int STEP = 5;
    public static final int NORMAL = 100;

    private static final String PREFS = "docaudio_prefs";
    private static final String PREF_SPEED = "reading_speed";

    private ReadingSpeed() { }

    public static int get(Context context) {
        return prefs(context).getInt(PREF_SPEED, NORMAL);
    }

    public static void set(Context context, int percent) {
        prefs(context).edit().putInt(PREF_SPEED, percent).apply();
    }

    /** For example 1x, 1.5x or 0.75x. */
    public static String label(int percent) {
        String fraction = percent % 100 == 0 ? ""
                : percent % 10 == 0 ? "." + percent % 100 / 10
                : percent % 100 < 10 ? ".0" + percent % 100
                : "." + percent % 100;
        return percent / 100 + fraction + "x";
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
