package com.msku.ceng.docaudio;

import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.view.View;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    // A sentence boundary is end punctuation followed by whitespace, or a blank line.
    private static final Pattern SENTENCE_BREAK = Pattern.compile("(?<=[.!?])\\s+|\\n\\s*\\n");
    // Keeps every TTS request well below TextToSpeech.getMaxSpeechInputLength().
    private static final int MAX_SENTENCE_LENGTH = 500;

    private List<String> sentenceList = new ArrayList<>();
    private int[] sentenceStarts = new int[0];
    private int[] sentenceEnds = new int[0];
    private int currentSentenceIndex = 0;

    private ScrollView scrollView;
    private final BackgroundColorSpan highlightSpan = new BackgroundColorSpan(Color.parseColor("#FFF59D"));
    private final ExecutorService loader = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reader);

        // The app is edge-to-edge (targetSdk 37), so keep the content clear of the system bars.
        View root = findViewById(R.id.readerRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        scrollView = findViewById(R.id.scrollView);

        // Görünümleri bağla
        txtBookText = findViewById(R.id.txtBookText);
        txtStatusInfo = findViewById(R.id.txtStatusInfo);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnPrev = findViewById(R.id.btnPrev);
        btnNext = findViewById(R.id.btnNext);
        btnSummarize = findViewById(R.id.btnSummarize);

        Uri documentUri = getIntent().getData();
        if (documentUri != null) {
            loadDocument(documentUri);
        } else {
            setText(fullPageText);
        }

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
                int result = tts.setLanguage(new Locale("tr", "TR"));                if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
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
                            clearHighlight();
                            txtStatusInfo.setText("Sayfa bitti!");
                        });
                    }
                }
            }

            @Override
            public void onError(String utteranceId) {
                onError(utteranceId, TextToSpeech.ERROR);
            }

            @Override
            public void onError(String utteranceId, int errorCode) {
                Log.e("ReaderActivity", "TTS error " + errorCode + " for " + utteranceId);
                runOnUiThread(() -> {
                    pauseReading();
                    Toast.makeText(ReaderActivity.this, R.string.reader_tts_error, Toast.LENGTH_LONG).show();
                });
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

    private void loadDocument(Uri uri) {
        txtStatusInfo.setText(R.string.reader_loading);
        loader.execute(() -> {
            String text;
            try {
                text = extractText(uri);
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> showLoadError(R.string.reader_load_failed));
                return;
            }
            String normalized = normalizeText(text);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (normalized.isEmpty()) {
                    showLoadError(R.string.reader_empty_document);
                } else {
                    setText(normalized);
                }
            });
        });
    }

    private void showLoadError(int messageRes) {
        txtStatusInfo.setText(messageRes);
        Toast.makeText(this, messageRes, Toast.LENGTH_LONG).show();
    }

    private String extractText(Uri uri) throws IOException {
        String mimeType = getContentResolver().getType(uri);
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("Cannot open " + uri);
            if ("application/pdf".equals(mimeType)) {
                PDFBoxResourceLoader.init(getApplicationContext());
                try (PDDocument document = PDDocument.load(in)) {
                    return new PDFTextStripper().getText(document);
                }
            }
            StringBuilder sb = new StringBuilder();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            char[] buffer = new char[8192];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                sb.append(buffer, 0, read);
            }
            return sb.toString();
        }
    }

    // Joins hard-wrapped lines into paragraphs and keeps blank lines as paragraph breaks.
    private static String normalizeText(String raw) {
        return raw.replace("\r", "")
                .replaceAll("[ \t\u00A0]+", " ")
                .replaceAll(" ?\n ?", "\n")
                .replaceAll("(?<!\n)\n(?!\n)", " ")
                .replaceAll("\n{3,}", "\n\n")
                .trim();
    }

    // Splits the text into sentences, remembering where each one sits in the text.
    private void splitSentences(String text) {
        List<String> sentences = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        Matcher matcher = SENTENCE_BREAK.matcher(text);
        int segmentStart = 0;
        while (matcher.find()) {
            addSegment(text, segmentStart, matcher.start(), sentences, starts);
            segmentStart = matcher.end();
        }
        addSegment(text, segmentStart, text.length(), sentences, starts);

        sentenceList = sentences;
        sentenceStarts = new int[sentences.size()];
        sentenceEnds = new int[sentences.size()];
        for (int i = 0; i < sentences.size(); i++) {
            sentenceStarts[i] = starts.get(i);
            sentenceEnds[i] = starts.get(i) + sentences.get(i).length();
        }
    }

    private static void addSegment(String text, int start, int end, List<String> sentences, List<Integer> starts) {
        while (start < end) {
            int chunkEnd = end;
            if (end - start > MAX_SENTENCE_LENGTH) {
                int lastSpace = text.lastIndexOf(' ', start + MAX_SENTENCE_LENGTH);
                chunkEnd = lastSpace > start ? lastSpace : start + MAX_SENTENCE_LENGTH;
            }
            if (chunkEnd > start) {
                sentences.add(text.substring(start, chunkEnd));
                starts.add(start);
            }
            start = chunkEnd;
            while (start < end && Character.isWhitespace(text.charAt(start))) start++;
        }
    }

    // Shows the text with every sentence tappable.
    private void setText(String text) {
        fullPageText = text;
        currentSentenceIndex = 0;
        splitSentences(text);

        SpannableString spannable = new SpannableString(text);
        for (int i = 0; i < sentenceList.size(); i++) {
            final int index = i;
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
            }, sentenceStarts[i], sentenceEnds[i], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        txtBookText.setMovementMethod(LinkMovementMethod.getInstance());
        txtBookText.setHighlightColor(Color.TRANSPARENT);
        txtBookText.setText(spannable, TextView.BufferType.SPANNABLE);
        scrollView.scrollTo(0, 0);
        txtStatusInfo.setText("Cümle: 0 / " + sentenceList.size());
    }

    // O an okunan cümleyi sarı yapma: only moves one span, so long documents stay fast.
    private void highlightSentence(int targetIndex) {
        if (targetIndex < 0 || targetIndex >= sentenceList.size()) return;
        Spannable text = (Spannable) txtBookText.getText();
        text.removeSpan(highlightSpan);
        text.setSpan(highlightSpan, sentenceStarts[targetIndex], sentenceEnds[targetIndex],
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        scrollToSentence(sentenceStarts[targetIndex]);
    }

    private void clearHighlight() {
        ((Spannable) txtBookText.getText()).removeSpan(highlightSpan);
    }

    private void scrollToSentence(int offset) {
        Layout layout = txtBookText.getLayout();
        if (layout == null) return;
        int y = txtBookText.getTop() + layout.getLineTop(layout.getLineForOffset(offset));
        scrollView.smoothScrollTo(0, y - scrollView.getHeight() / 3);
    }

    @Override
    protected void onDestroy() {
        loader.shutdownNow();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }
}