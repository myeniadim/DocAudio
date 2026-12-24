package com.msku.ceng.docaudio.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.util.DictationText;
import com.msku.ceng.docaudio.util.Languages;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Speech-to-text for the inputs of a sheet. The spoken words go straight into the field, no audio is stored.
 * One field listens at a time. The caller checks the microphone permission before {@link #start}.
 */
public class Dictation {

    public interface Listener {
        void onListeningChanged(boolean listening);

        void onPermissionMissing();
    }

    /** An input with its microphone button and status row. */
    public static class Field {
        private final EditText input;
        private final ImageButton mic;
        private final View status;
        private final WaveformView wave;
        private final TextView message;

        public Field(EditText input, ImageButton mic, View status) {
            this.input = input;
            this.mic = mic;
            this.status = status;
            this.wave = status.findViewById(R.id.dictationWave);
            this.message = status.findViewById(R.id.dictationMessage);
        }
    }

    private final Context context;
    private final Listener listener;
    private final List<Field> fields = new ArrayList<>();
    private SpeechRecognizer recognizer;
    private Locale language;

    // The field that is listening, and the part of its text that holds the spoken words.
    @Nullable
    private Field active;
    private int spokenStart, spokenEnd;
    private String textBefore, textAfter;
    private ForegroundColorSpan unfinishedSpan;
    private boolean stopping, writing;

    public Dictation(Context context, Locale language, Listener listener) {
        this.context = context;
        this.language = language;
        this.listener = listener;
    }

    /** The language to listen for. Ends a dictation that is going on in another one. */
    public void setLanguage(Locale language) {
        cancel();
        this.language = language;
    }

    public void addField(Field field) {
        fields.add(field);
        showIdle(field);
        field.input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                // Typing takes over: keep what is there and stop listening.
                if (field == active && !writing) cancel();
            }
        });
    }

    public boolean isListening(Field field) {
        return field == active;
    }

    public void start(Field field) {
        cancel();
        showMicOff(false);
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            showError(field, context.getString(R.string.dictation_unavailable));
            return;
        }

        Editable text = field.input.getText();
        // Without a cursor in the field the words go to the end.
        boolean hasCursor = field.input.hasFocus() && field.input.getSelectionStart() >= 0;
        int from = hasCursor ? Math.min(field.input.getSelectionStart(), field.input.getSelectionEnd()) : text.length();
        int to = hasCursor ? Math.max(field.input.getSelectionStart(), field.input.getSelectionEnd()) : text.length();
        textBefore = text.subSequence(0, from).toString();
        textAfter = text.subSequence(to, text.length()).toString();
        spokenStart = from;
        spokenEnd = to;
        stopping = false;
        active = field;

        field.mic.setImageResource(R.drawable.ic_stop);
        field.mic.setBackgroundResource(R.drawable.bg_primary_button);
        field.mic.setContentDescription(context.getString(R.string.dictation_stop));
        field.wave.setLoudness(0);
        field.wave.setVisibility(View.VISIBLE);
        showMessage(field, context.getString(R.string.dictation_listening, Languages.name(language)), R.color.text_primary);
        listener.onListeningChanged(true);

        recognizer = SpeechRecognizer.createSpeechRecognizer(context);
        recognizer.setRecognitionListener(new SessionListener(recognizer));
        recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Languages.withRegion(language).toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true));
    }

    /** Stops listening and waits for the last words. A second call ends at once. */
    public void stop() {
        if (active == null) return;
        if (stopping) {
            cancel();
            return;
        }
        stopping = true;
        recognizer.stopListening();
    }

    /** Ends at once and keeps the words that are already in the field. */
    public void cancel() {
        if (active == null) return;
        Field field = active;
        finish();
        showIdle(field);
    }

    /** Shows every microphone as switched off (no permission) or back to normal. */
    public void showMicOff(boolean off) {
        for (Field field : fields) {
            if (field == active) continue;
            showIdle(field);
            if (!off) continue;
            field.mic.setImageResource(R.drawable.ic_mic_off);
            field.mic.setBackgroundResource(R.drawable.bg_mic_off);
            showError(field, context.getString(R.string.dictation_mic_off));
        }
    }

    private void finish() {
        Field field = active;
        active = null;
        if (unfinishedSpan != null) {
            field.input.getText().removeSpan(unfinishedSpan);
            unfinishedSpan = null;
        }
        recognizer.destroy();
        recognizer = null;
        listener.onListeningChanged(false);
    }

    private void showIdle(Field field) {
        field.mic.setImageResource(R.drawable.ic_mic);
        field.mic.setBackgroundResource(R.drawable.bg_input);
        field.mic.setContentDescription(context.getString(R.string.dictation_start));
        field.wave.setVisibility(View.GONE);
        field.status.setVisibility(View.GONE);
    }

    private void showError(Field field, String text) {
        showMessage(field, text, R.color.status_error);
    }

    private void showMessage(Field field, String text, int color) {
        field.message.setText(text);
        field.message.setTextColor(ContextCompat.getColor(context, color));
        field.status.setVisibility(View.VISIBLE);
    }

    // Replaces the words heard so far. Words that can still change are drawn lighter.
    private void write(String spoken, boolean unfinished) {
        String words = DictationText.fit(textBefore, spoken, textAfter, language);
        if (words.isEmpty()) return;
        Editable text = active.input.getText();
        writing = true;
        if (unfinishedSpan != null) text.removeSpan(unfinishedSpan);
        unfinishedSpan = null;
        text.replace(spokenStart, spokenEnd, words);
        spokenEnd = spokenStart + words.length();
        if (unfinished) {
            unfinishedSpan = new ForegroundColorSpan(ContextCompat.getColor(context, R.color.text_secondary));
            text.setSpan(unfinishedSpan, spokenStart, spokenEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        active.input.setSelection(spokenEnd);
        writing = false;
    }

    private static String firstResult(Bundle results) {
        List<String> found = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return found == null || found.isEmpty() || found.get(0) == null ? "" : found.get(0);
    }

    private String errorText(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_NO_MATCH:
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return context.getString(R.string.dictation_no_speech);
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return context.getString(R.string.dictation_no_network);
            case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED:
            case SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE:
                return context.getString(R.string.dictation_language_missing, Languages.name(language));
            default:
                return context.getString(R.string.dictation_failed);
        }
    }

    /** Events of one recognizer. Late events of a recognizer that was already dropped are ignored. */
    private class SessionListener implements RecognitionListener {
        private final SpeechRecognizer owner;
        private boolean heardWords;

        SessionListener(SpeechRecognizer owner) {
            this.owner = owner;
        }

        private boolean isOver() {
            return active == null || owner != recognizer;
        }

        @Override
        public void onPartialResults(Bundle partialResults) {
            if (isOver()) return;
            String words = firstResult(partialResults);
            if (words.trim().isEmpty()) return;
            heardWords = true;
            write(words, true);
        }

        @Override
        public void onResults(Bundle results) {
            if (isOver()) return;
            String words = firstResult(results);
            if (words.trim().isEmpty()) {
                onError(SpeechRecognizer.ERROR_NO_MATCH);
                return;
            }
            write(words, false);
            cancel();
        }

        @Override
        public void onError(int error) {
            if (isOver()) return;
            Field field = active;
            cancel();
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                listener.onPermissionMissing();
            } else if (!heardWords) {
                showError(field, errorText(error));
            }
        }

        @Override
        public void onRmsChanged(float rmsdB) {
            // The recognizer reports about -2 dB (quiet) to 10 dB (loud).
            if (!isOver()) active.wave.setLoudness((rmsdB + 2) / 12);
        }

        @Override
        public void onReadyForSpeech(Bundle params) { }

        @Override
        public void onBeginningOfSpeech() { }

        @Override
        public void onBufferReceived(byte[] buffer) { }

        @Override
        public void onEndOfSpeech() { }

        @Override
        public void onEvent(int eventType, Bundle params) { }
    }
}
