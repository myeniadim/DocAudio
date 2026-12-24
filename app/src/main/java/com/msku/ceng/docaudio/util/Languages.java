package com.msku.ceng.docaudio.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.icu.util.ULocale;
import android.os.Build;
import android.view.textclassifier.TextClassificationManager;
import android.view.textclassifier.TextLanguage;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The two kinds of language in the app: every document has its own reading language, and the user speaks one
 * or more languages in which the notes are kept (dictation and word translations).
 */
public final class Languages {

    private static final String PREFS = "docaudio_prefs";
    private static final String PREF_SPOKEN = "spoken_languages";
    private static final String PREF_NOTE = "note_language";
    private static final String PREF_ADDED = "added_languages";

    // Every language that can be added. Android has voices and speech recognition for them.
    private static final String[] CODES = {"ar", "bn", "bg", "ca", "zh", "hr", "cs", "da", "nl", "en", "et",
            "fil", "fi", "fr", "de", "el", "gu", "he", "hi", "hu", "is", "id", "it", "ja", "kn", "km", "ko",
            "lv", "lt", "ms", "ml", "mr", "ne", "nb", "pl", "pt", "pa", "ro", "ru", "sr", "si", "sk", "es",
            "sw", "sv", "ta", "te", "th", "tr", "uk", "ur", "vi"};

    // Enough text to recognise a language, without sending a whole book through the classifier.
    private static final int DETECT_LENGTH = 1000;
    private static final float DETECT_CONFIDENCE = 0.5f;

    private Languages() { }

    public static List<Locale> all() {
        List<Locale> languages = new ArrayList<>();
        for (String code : CODES) languages.add(new Locale(code));
        return languages;
    }

    /** The languages the user speaks, in the order they were chosen. At first only the language of the phone. */
    public static List<Locale> spoken(Context context) {
        String saved = prefs(context).getString(PREF_SPOKEN, "");
        List<Locale> languages = new ArrayList<>();
        for (String tag : saved.split(",")) {
            if (!tag.isEmpty()) languages.add(Locale.forLanguageTag(tag));
        }
        if (languages.isEmpty()) languages.add(new Locale(Locale.getDefault().getLanguage()));
        return languages;
    }

    /** Adds or removes a spoken language. The last one always stays. */
    public static void toggleSpoken(Context context, Locale language) {
        List<Locale> languages = spoken(context);
        if (!languages.remove(language)) {
            languages.add(language);
        } else if (languages.isEmpty()) {
            return;
        }
        List<String> tags = new ArrayList<>();
        for (Locale spoken : languages) tags.add(spoken.toLanguageTag());
        prefs(context).edit().putString(PREF_SPOKEN, String.join(",", tags)).apply();
    }

    /** The spoken language used for notes at the moment: the one chosen last in the note sheet. */
    public static Locale forNotes(Context context) {
        List<Locale> languages = spoken(context);
        Locale chosen = Locale.forLanguageTag(prefs(context).getString(PREF_NOTE, ""));
        return languages.contains(chosen) ? chosen : languages.get(0);
    }

    /** Switches the notes to the next spoken language. */
    public static Locale nextForNotes(Context context) {
        List<Locale> languages = spoken(context);
        Locale next = languages.get((languages.indexOf(forNotes(context)) + 1) % languages.size());
        prefs(context).edit().putString(PREF_NOTE, next.toLanguageTag()).apply();
        return next;
    }

    /** The user's short list: the spoken languages, English, the phone's language and the ones added since. */
    public static Set<Locale> mine(Context context) {
        Set<Locale> languages = new LinkedHashSet<>(spoken(context));
        languages.add(new Locale("en"));
        languages.add(new Locale(Locale.getDefault().getLanguage()));
        for (String tag : prefs(context).getStringSet(PREF_ADDED, Collections.emptySet())) {
            languages.add(Locale.forLanguageTag(tag));
        }
        return languages;
    }

    /** Keeps a language in the short list. */
    public static void add(Context context, Locale language) {
        // The stored set must not be changed, so work on a copy.
        Set<String> added = new HashSet<>(prefs(context).getStringSet(PREF_ADDED, Collections.emptySet()));
        if (added.add(language.toLanguageTag())) {
            prefs(context).edit().putStringSet(PREF_ADDED, added).apply();
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The name in English, like the rest of the interface. */
    public static String name(Locale language) {
        return language.getDisplayLanguage(Locale.ENGLISH);
    }

    /** The name in the language itself, for example Türkçe. */
    public static String ownName(Locale language) {
        return language.getDisplayLanguage(language);
    }

    /** Adds the usual country (tr becomes tr-TR), which speech recognition services expect. */
    public static Locale withRegion(Locale language) {
        if (language.getLanguage().equals(Locale.getDefault().getLanguage())
                && !Locale.getDefault().getCountry().isEmpty()) {
            return new Locale(language.getLanguage(), Locale.getDefault().getCountry());
        }
        return new Locale(language.getLanguage(), ULocale.addLikelySubtags(ULocale.forLocale(language)).getCountry());
    }

    /** Guesses the language of a text on the phone itself, or returns null when that is not possible. */
    @Nullable
    @WorkerThread
    public static Locale detect(Context context, String text) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || text.trim().isEmpty()) return null;
        try {
            TextLanguage found = context.getSystemService(TextClassificationManager.class).getTextClassifier()
                    .detectLanguage(new TextLanguage.Request.Builder(
                            text.substring(0, Math.min(text.length(), DETECT_LENGTH))).build());
            if (found.getLocaleHypothesisCount() == 0) return null;
            ULocale best = found.getLocale(0);
            return found.getConfidenceScore(best) >= DETECT_CONFIDENCE ? new Locale(best.getLanguage()) : null;
        } catch (RuntimeException e) {
            return null; // The phone has no working text classifier; the user can still choose.
        }
    }
}
