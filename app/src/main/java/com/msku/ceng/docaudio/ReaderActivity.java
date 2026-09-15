package com.msku.ceng.docaudio;

import android.graphics.Color;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public class ReaderActivity extends AppCompatActivity {

    private TextView txtBookText, txtStatusInfo;
    private Button btnPlayPause, btnPrev, btnNext, btnSummarize;

    private TextToSpeech tts;
    private boolean isTtsReady = false;
    private boolean isPlaying = false;

    // Örnek kitap metnimiz
    private String fullPageText = "Yapay zeka destekli sesli kitap projesine hoş geldiniz. "
            + "Bu sistem metinleri cümle düzeyinde analiz eder ve seslendirir. "
            + "Herhangi bir cümleye doğrudan parmağınızla dokunarak oradan dinlemeye başlayabilirsiniz. "
            + "Alt kısımdaki butonlar sayesinde cümleler arasında podcast gibi kolayca gezinebilirsiniz. "
            + "İlerleyen aşamalarda bu sayfadaki metin Google Gemini API ile otomatik olarak özetlenecektir.";

    private List<String> sentenceList = new ArrayList<>();
    private int currentSentenceIndex = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reader);

        // Görünümleri bağla
        txtBookText = findViewById(R.id.txtBookText);
        txtStatusInfo = findViewById(R.id.txtStatusInfo);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnPrev = findViewById(R.id.btnPrev);
        btnNext = findViewById(R.id.btnNext);
        btnSummarize = findViewById(R.id.btnSummarize);

        // Metni noktalardan temizce cümlelere ayır
        sentenceList = Arrays.asList(fullPageText.split("(?<=[.!?])\\s+"));

        // Ekrana tıklanabilir metni bas
        renderClickableText();

        // TTS başlat
        initTTS();

        // Buton tıklamaları
        btnPlayPause.setOnClickListener(v -> togglePlayPause());

        btnNext.setOnClickListener(v -> {
            if (currentSentenceIndex < sentenceList.size() - 1) {
                currentSentenceIndex++;
                speakCurrentSentence();
            }
        });

        btnPrev.setOnClickListener(v -> {
            if (currentSentenceIndex > 0) {
                currentSentenceIndex--;
                speakCurrentSentence();
            }
        });

        btnSummarize.setOnClickListener(v -> {
            pauseReading();
            Toast.makeText(this, "Gemini özeti sonraki adımda eklenecek!", Toast.LENGTH_SHORT).show();
        });
    }

    private void initTTS() {
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int result = tts.setLanguage(new Locale("tr", "TR"));
                if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                    isTtsReady = true;
                    setupUtteranceListener();
                }
            }
        });
    }

    private void setupUtteranceListener() {
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                runOnUiThread(() -> {
                    highlightSentence(currentSentenceIndex);
                    txtStatusInfo.setText("Cümle: " + (currentSentenceIndex + 1) + " / " + sentenceList.size());
                });
            }

            @Override
            public void onDone(String utteranceId) {
                if (isPlaying) {
                    currentSentenceIndex++;
                    if (currentSentenceIndex < sentenceList.size()) {
                        speakCurrentSentence();
                    } else {
                        runOnUiThread(() -> {
                            pauseReading();
                            currentSentenceIndex = 0;
                            renderClickableText();
                            txtStatusInfo.setText("Sayfa bitti!");
                        });
                    }
                }
            }

            @Override
            public void onError(String utteranceId) {
                isPlaying = false;
            }
        });
    }

    private void togglePlayPause() {
        if (isPlaying) {
            pauseReading();
        } else {
            startReading();
        }
    }

    private void startReading() {
        if (!isTtsReady) return;
        isPlaying = true;
        btnPlayPause.setText("Durdur");
        speakCurrentSentence();
    }

    private void pauseReading() {
        isPlaying = false;
        btnPlayPause.setText("Oynat");
        if (tts != null) {
            tts.stop();
        }
    }

    private void speakCurrentSentence() {
        if (currentSentenceIndex < sentenceList.size()) {
            String sentence = sentenceList.get(currentSentenceIndex);
            tts.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, "UTTERANCE_" + currentSentenceIndex);
        }
    }

    // Cümleleri tıklanabilir yapma
    private void renderClickableText() {
        SpannableString spannable = new SpannableString(fullPageText);
        int searchStart = 0;

        for (int i = 0; i < sentenceList.size(); i++) {
            final int index = i;
            String sentence = sentenceList.get(i);
            int start = fullPageText.indexOf(sentence, searchStart);
            if (start != -1) {
                int end = start + sentence.length();
                searchStart = end;

                spannable.setSpan(new ClickableSpan() {
                    @Override
                    public void onClick(@NonNull View widget) {
                        currentSentenceIndex = index;
                        startReading();
                    }

                    @Override
                    public void updateDrawState(@NonNull TextPaint ds) {
                        super.updateDrawState(ds);
                        ds.setUnderlineText(false);
                        ds.setColor(Color.parseColor("#2C2C2C"));
                    }
                }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }

        txtBookText.setMovementMethod(LinkMovementMethod.getInstance());
        txtBookText.setHighlightColor(Color.TRANSPARENT);
        txtBookText.setText(spannable);
    }

    // O an okunan cümleyi sarı yapma
    private void highlightSentence(int targetIndex) {
        SpannableString spannable = new SpannableString(fullPageText);
        int searchStart = 0;

        for (int i = 0; i < sentenceList.size(); i++) {
            final int index = i;
            String sentence = sentenceList.get(i);
            int start = fullPageText.indexOf(sentence, searchStart);
            if (start != -1) {
                int end = start + sentence.length();
                searchStart = end;

                // Tıklanabilirlik korunsun
                spannable.setSpan(new ClickableSpan() {
                    @Override
                    public void onClick(@NonNull View widget) {
                        currentSentenceIndex = index;
                        startReading();
                    }
                    @Override
                    public void updateDrawState(@NonNull TextPaint ds) {
                        super.updateDrawState(ds);
                        ds.setUnderlineText(false);
                        ds.setColor(Color.parseColor("#2C2C2C"));
                    }
                }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

                // Eğer okunan cümle buysa arkasını sarı boya
                if (i == targetIndex) {
                    spannable.setSpan(
                            new BackgroundColorSpan(Color.parseColor("#FFF59D")),
                            start,
                            end,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    );
                }
            }
        }
        txtBookText.setText(spannable);
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }
}