package com.msku.ceng.docaudio.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;

import androidx.annotation.Nullable;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.Set;

/** Which of the phone's voices reads documents aloud. One choice for every language. */
public final class ReadingVoice {

    /** The voice the phone itself uses for a language. */
    public static final String DEFAULT = "";

    private static final String PREFS = "docaudio_prefs";
    private static final String PREF_VOICE = "reading_voice_";

    // Google's engine lists the default voice of every country a second time, marked with this feature.
    private static final String FEATURE_DEFAULT_VOICE = "legacySetLanguageVoice";

    // Enough of the text to judge a voice by.
    private static final int SAMPLE_MIN = 40;
    private static final int SAMPLE_MAX = 160;

    private ReadingVoice() { }

    /** The name of the voice chosen for a language, or {@link #DEFAULT}. */
    public static String get(Context context, Locale language) {
        return prefs(context).getString(PREF_VOICE + language.toLanguageTag(), DEFAULT);
    }

    public static void set(Context context, Locale language, String name) {
        prefs(context).edit().putString(PREF_VOICE + language.toLanguageTag(), name).apply();
    }

    /** The languages, out of the given ones, for which another voice than the default was chosen. */
    public static List<Locale> chosen(Context context, Collection<Locale> languages) {
        List<Locale> chosen = new ArrayList<>();
        for (Locale language : languages) {
            if (!get(context, language).equals(DEFAULT)) chosen.add(language);
        }
        return chosen;
    }

    /** Something to try a voice with when no document is open: the language's own name and today's date. */
    public static String sample(Locale language) {
        return Languages.ownName(language) + ". "
                + DateFormat.getDateInstance(DateFormat.FULL, language).format(new Date());
    }

    /**
     * Makes the engine speak a language with a voice. A voice that is no longer on the phone is replaced by
     * the default one. Returns false if the phone has no voice for the language at all.
     */
    public static boolean apply(TextToSpeech tts, Locale language, String name) {
        if (tts.setLanguage(language) < TextToSpeech.LANG_AVAILABLE) return false;
        if (name.equals(DEFAULT)) return true;
        for (Voice voice : voices(tts)) {
            if (voice.getName().equals(name) && isUsable(voice)) {
                // If this fails the engine keeps the default voice set above.
                tts.setVoice(voice);
                break;
            }
        }
        return true;
    }

    /**
     * The voices for a language, those of the default voice's country first. Voices that need the internet
     * come after all the others.
     */
    public static List<Voice> available(TextToSpeech tts, Locale language) {
        List<Voice> found = new ArrayList<>();
        if (tts.setLanguage(language) < TextToSpeech.LANG_AVAILABLE) return found;
        Voice standard = tts.getVoice();
        // The engine may use another code than the app, for example cmn for zh.
        Locale spoken = standard != null ? standard.getLocale() : language;
        for (Voice voice : voices(tts)) {
            String code = code(voice.getLocale());
            if ((code.equals(code(language)) || code.equals(code(spoken))) && isUsable(voice)
                    && !voice.getFeatures().contains(FEATURE_DEFAULT_VOICE)) {
                found.add(voice);
            }
        }
        found.sort(Comparator.comparing(Voice::isNetworkConnectionRequired)
                .thenComparing(voice -> !voice.getLocale().getCountry().equals(spoken.getCountry()))
                .thenComparing(voice -> voice.getLocale().getDisplayCountry(Locale.ENGLISH))
                .thenComparing(Voice::getName));
        return found;
    }

    /** A short piece of the document to try a voice with, starting at a sentence. */
    public static String sample(List<String> sentences, int index) {
        StringBuilder text = new StringBuilder();
        for (int i = index; i < sentences.size() && text.length() < SAMPLE_MIN; i++) {
            if (text.length() > 0) text.append(' ');
            text.append(sentences.get(i));
        }
        if (text.length() <= SAMPLE_MAX) return text.toString();
        int end = text.lastIndexOf(" ", SAMPLE_MAX);
        return text.substring(0, end > 0 ? end : SAMPLE_MAX);
    }

    /** Whether the voice the engine speaks with now needs the internet. */
    public static boolean isOnline(TextToSpeech tts) {
        Voice voice = tts.getVoice();
        return voice != null && voice.isNetworkConnectionRequired();
    }

    private static boolean isUsable(Voice voice) {
        return !voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED);
    }

    private static Set<Voice> voices(TextToSpeech tts) {
        @Nullable Set<Voice> voices = tts.getVoices();
        return voices != null ? voices : Collections.emptySet();
    }

    // Engines write languages with two or three letters.
    private static String code(Locale locale) {
        try {
            return locale.getISO3Language();
        } catch (MissingResourceException e) {
            return locale.getLanguage();
        }
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
