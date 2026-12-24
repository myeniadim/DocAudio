package com.msku.ceng.docaudio.activities;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.snackbar.Snackbar;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.AppDatabase;
import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.fragments.AddNoteSheet;
import com.msku.ceng.docaudio.fragments.LanguageSheet;
import com.msku.ceng.docaudio.ui.SelectionToolbar;
import com.msku.ceng.docaudio.util.Documents;
import com.msku.ceng.docaudio.util.Languages;
import com.msku.ceng.docaudio.util.Sentences;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;

public class ReaderActivity extends AppCompatActivity implements AddNoteSheet.Host {

    private TextView txtBookText, txtStatusInfo, txtDocTitle;
    private MaterialButton btnPlayPause;
    private Button btnPrev, btnNext, btnBack;
    private LinearProgressIndicator readingProgress;

    private TextToSpeech tts;
    private boolean isTtsConnected = false;
    // True once the engine speaks the reading language.
    private boolean isTtsReady = false;
    private boolean isPlaying = false;

    private String fullPageText = "";

    // Language the text is read in: the one chosen for this book, or a guess from the text. Null until known.
    private Locale readingLanguage;
    private boolean isEnglishSample = false;

    // Extras the library and the Notes tab use to open the reader.
    /** "tr" or "en": which built-in sample to show (used when no document is given). */
    public static final String EXTRA_SAMPLE_LANGUAGE = "sampleLanguage";
    /** Character offset to jump to once the text is shown (from a note). */
    public static final String EXTRA_JUMP_OFFSET = "jumpOffset";
    /** Sentence index to continue from once the text is shown (from the library). */
    public static final String EXTRA_RESUME_SENTENCE = "resumeSentence";
    private int pendingOffset = -1;
    private int pendingSentence = -1;
    private MaterialButton btnLanguage;
    private SelectionToolbar selectionToolbar;

    // Notes are stored per document; each sample text has its own key.
    private String documentKey = "";
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();

    // The colour marks of saved notes in the text and the note each one belongs to, kept so they can be
    // redrawn after the list changes them and so a highlight can be found again.
    private final Map<Object, Note> noteSpans = new LinkedHashMap<>();
    private final ActivityResultLauncher<Intent> notesLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), this::onNotesClosed);

    // Keeps every TTS request well below TextToSpeech.getMaxSpeechInputLength().
    private static final int MAX_SENTENCE_LENGTH = 500;

    private List<String> sentenceList = new ArrayList<>();
    private int[] sentenceStarts = new int[0];
    private int[] sentenceEnds = new int[0];
    private int currentSentenceIndex = 0;

    private ScrollView scrollView;
    private BackgroundColorSpan highlightSpan;
    private final ExecutorService loader = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_reader);
        highlightSpan = new BackgroundColorSpan(ContextCompat.getColor(this, R.color.reader_highlight));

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
        btnBack = findViewById(R.id.btnBack);
        txtDocTitle = findViewById(R.id.txtDocTitle);
        readingProgress = findViewById(R.id.readingProgress);

        btnLanguage = findViewById(R.id.btnLanguage);

        // Long-pressing text selects it; our own toolbar replaces the system menu.
        selectionToolbar = new SelectionToolbar(this, txtBookText, findViewById(R.id.appBarDivider),
                new SelectionToolbar.Listener() {
                    @Override
                    public void onSelectionStarted() {
                        pauseReading();
                    }

                    @Override
                    public boolean hasHighlight(int start, int end) {
                        return !highlightSpansIn(start, end).isEmpty();
                    }

                    @Override
                    public void onAction(SelectionToolbar.Action action, int start, int end, String text) {
                        onSelectionAction(action, start, end, text);
                    }
                });
        txtBookText.setCustomSelectionActionModeCallback(selectionToolbar);
        setupTapToRead();

        btnBack.setOnClickListener(v -> finish());
        findViewById(R.id.btnNotes).setOnClickListener(v -> {
            pauseReading();
            Intent intent = new Intent(this, NotesActivity.class);
            intent.putExtra(NotesActivity.EXTRA_DOC_KEY, currentDocumentKey());
            intent.putExtra(NotesActivity.EXTRA_DOC_TITLE, txtDocTitle.getText().toString());
            notesLauncher.launch(intent);
        });
        Uri documentUri = getIntent().getData();
        pendingOffset = getIntent().getIntExtra(EXTRA_JUMP_OFFSET, -1);
        pendingSentence = getIntent().getIntExtra(EXTRA_RESUME_SENTENCE, -1);
        btnLanguage.setOnClickListener(v -> chooseLanguage());
        getSupportFragmentManager().setFragmentResultListener(LanguageSheet.REQUEST, this,
                (request, result) -> onLanguageChosen(result.getString(LanguageSheet.RESULT_LANGUAGE, "")));

        if (documentUri != null) {
            documentKey = documentUri.toString();
            txtDocTitle.setText(Documents.displayName(this, documentUri, getString(R.string.reader_sample_title)));
            loadDocument(documentUri);
        } else {
            isEnglishSample = "en".equals(getIntent().getStringExtra(EXTRA_SAMPLE_LANGUAGE));
            documentKey = isEnglishSample ? "sample-en" : "sample-tr";
            txtDocTitle.setText(isEnglishSample ? R.string.library_sample_english : R.string.library_sample_turkish);
            setText(getString(isEnglishSample ? R.string.reader_sample_english : R.string.reader_sample_turkish));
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
    }

    private String currentDocumentKey() {
        return documentKey;
    }

    // A highlight is saved straight away; the other actions open the add-note sheet.
    private void onSelectionAction(SelectionToolbar.Action action, int start, int end, String text) {
        if (sentenceList.isEmpty()) return;
        if (action == SelectionToolbar.Action.REMOVE_HIGHLIGHT) {
            removeHighlights(start, end);
            return;
        }
        int index = sentenceIndexAt(start);
        String sentence = sentenceList.get(index);
        boolean insideSentence = end <= sentenceEnds[index];
        // A selection that spans sentences is quoted on its own instead of inside one sentence.
        String quotedSentence = insideSentence ? sentence : text;
        int markStart = insideSentence ? start - sentenceStarts[index] : -1;
        int markEnd = insideSentence ? end - sentenceStarts[index] : -1;

        if (action == SelectionToolbar.Action.HIGHLIGHT) {
            Note note = new Note();
            note.docKey = currentDocumentKey();
            note.docTitle = txtDocTitle.getText().toString();
            note.type = Note.TYPE_HIGHLIGHT;
            note.startOffset = start;
            note.endOffset = end;
            note.quote = text;
            note.sentence = sentence;
            note.createdAt = System.currentTimeMillis();
            saveNote(note);
            return;
        }

        String type = action == SelectionToolbar.Action.WORD ? Note.TYPE_WORD
                : action == SelectionToolbar.Action.QUESTION ? Note.TYPE_QUESTION : Note.TYPE_TEXT;
        // The sentences around the selection give an AI translation its context.
        String previous = index > 0 ? sentenceList.get(index - 1) : "";
        String next = index + 1 < sentenceList.size() ? sentenceList.get(index + 1) : "";
        AddNoteSheet.newInstance(currentDocumentKey(), txtDocTitle.getText().toString(), type, start, end,
                text, quotedSentence, index + 1, markStart, markEnd, previous, next)
                .show(getSupportFragmentManager(), "add-note");
    }

    // The marks of the highlights that share at least one character with the range (end exclusive).
    private List<Object> highlightSpansIn(int start, int end) {
        List<Object> found = new ArrayList<>();
        for (Map.Entry<Object, Note> entry : noteSpans.entrySet()) {
            Note note = entry.getValue();
            if (Note.TYPE_HIGHLIGHT.equals(note.type) && note.startOffset < end && note.endOffset > start) {
                found.add(entry.getKey());
            }
        }
        return found;
    }

    // Removes every highlight the selection touches, as a whole. Other notes stay.
    private void removeHighlights(int start, int end) {
        Spannable text = (Spannable) txtBookText.getText();
        List<Note> removed = new ArrayList<>();
        for (Object span : highlightSpansIn(start, end)) {
            text.removeSpan(span);
            removed.add(noteSpans.remove(span));
        }
        dbExecutor.execute(() -> {
            for (Note note : removed) AppDatabase.get(this).noteDao().delete(note);
            runOnUiThread(() -> showMessage(R.string.highlight_removed));
        });
    }

    @Override
    public void onNoteReady(Note note) {
        saveNote(note);
    }

    private void saveNote(Note note) {
        dbExecutor.execute(() -> {
            note.id = AppDatabase.get(this).noteDao().insert(note);
            runOnUiThread(() -> {
                applyNote(note);
                showMessage(R.string.note_saved);
            });
        });
    }

    // Back from the notes list: redraw the marks (notes may have been deleted) and jump to a chosen note.
    private void onNotesClosed(ActivityResult result) {
        Spannable text = (Spannable) txtBookText.getText();
        for (Object span : noteSpans.keySet()) text.removeSpan(span);
        noteSpans.clear();
        loadNotes();
        Intent data = result.getData();
        if (result.getResultCode() == RESULT_OK && data != null && data.hasExtra(NotesActivity.EXTRA_OFFSET)) {
            int index = sentenceIndexAt(data.getIntExtra(NotesActivity.EXTRA_OFFSET, 0));
            currentSentenceIndex = index;
            highlightSentence(index);
            showProgress(index + 1);
        }
    }

    // A short message in the app's own style, shown just above the player.
    private void showMessage(int messageRes) {
        Snackbar snackbar = Snackbar.make(findViewById(R.id.readerRoot), messageRes, Snackbar.LENGTH_SHORT);
        snackbar.setAnchorView(R.id.playerWrap);
        snackbar.setBackgroundTint(ContextCompat.getColor(this, R.color.border_default));
        snackbar.setTextColor(ContextCompat.getColor(this, R.color.bg_app));
        TextView text = snackbar.getView().findViewById(com.google.android.material.R.id.snackbar_text);
        text.setTextSize(14);
        text.setTypeface(text.getTypeface(), android.graphics.Typeface.BOLD);
        snackbar.show();
    }

    private void loadNotes() {
        final String key = currentDocumentKey();
        dbExecutor.execute(() -> {
            List<Note> notes = AppDatabase.get(this).noteDao().forDocument(key);
            runOnUiThread(() -> {
                if (isDestroyed() || !key.equals(currentDocumentKey())) return;
                for (Note note : notes) applyNote(note);
            });
        });
    }

    // Marks the noted text with the colour of its note type. Skipped when the text no longer matches.
    private void applyNote(Note note) {
        CharSequence shown = txtBookText.getText();
        if (!(shown instanceof Spannable)) return;
        if (note.startOffset < 0 || note.endOffset > shown.length() || note.endOffset <= note.startOffset) return;
        if (note.quote != null
                && !shown.subSequence(note.startOffset, note.endOffset).toString().equals(note.quote)) return;
        int color;
        switch (note.type) {
            case Note.TYPE_HIGHLIGHT: color = R.color.mark_highlight; break;
            case Note.TYPE_WORD: color = R.color.note_vocab_container; break;
            case Note.TYPE_QUESTION: color = R.color.note_question_container; break;
            default: color = R.color.note_text_container; break;
        }
        BackgroundColorSpan span = new BackgroundColorSpan(ContextCompat.getColor(this, color));
        ((Spannable) shown).setSpan(span, note.startOffset, note.endOffset, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        noteSpans.put(span, note);
    }

    // The language chosen for this book, otherwise a guess from the text, otherwise the user's own.
    private void loadLanguage(String text) {
        dbExecutor.execute(() -> {
            String saved = AppDatabase.get(this).bookDao().language(documentKey);
            Locale guess = saved != null ? Locale.forLanguageTag(saved) : Languages.detect(this, text);
            Locale language = guess != null ? guess : Languages.forNotes(this);
            Languages.add(this, language);
            runOnUiThread(() -> {
                // The user may have chosen one in the meantime.
                if (!isDestroyed() && readingLanguage == null) setReadingLanguage(language);
            });
        });
    }

    private void setReadingLanguage(Locale language) {
        readingLanguage = language;
        btnLanguage.setText(language.toLanguageTag().toUpperCase(Locale.ROOT));
        btnLanguage.setContentDescription(getString(R.string.reader_language_description, Languages.name(language)));
        applyLanguage();
    }

    // Called when the engine connects and when the language changes, whichever comes last does the work.
    private void applyLanguage() {
        if (!isTtsConnected || readingLanguage == null) return;
        isTtsReady = tts.setLanguage(readingLanguage) >= TextToSpeech.LANG_AVAILABLE;
    }

    private boolean canSpeak() {
        if (isTtsConnected && readingLanguage != null && !isTtsReady) {
            // The voice may have been installed since the last try.
            applyLanguage();
            if (!isTtsReady) {
                Toast.makeText(this, getString(R.string.reader_language_missing, Languages.name(readingLanguage)),
                        Toast.LENGTH_LONG).show();
            }
        }
        return isTtsReady;
    }

    // Offers the languages the phone has a voice for.
    private void chooseLanguage() {
        if (!isTtsConnected || readingLanguage == null
                || getSupportFragmentManager().findFragmentByTag("language") != null) return;
        pauseReading();
        List<Locale> voices = new ArrayList<>();
        for (Locale language : Languages.all()) {
            if (tts.isLanguageAvailable(language) >= TextToSpeech.LANG_AVAILABLE) voices.add(language);
        }
        LanguageSheet.forReading(this, voices, readingLanguage).show(getSupportFragmentManager(), "language");
    }

    private void onLanguageChosen(String tag) {
        pauseReading();
        setReadingLanguage(Locale.forLanguageTag(tag));
        dbExecutor.execute(() -> AppDatabase.get(this).bookDao().setLanguage(documentKey, tag));
    }

    private void showPlaying(boolean playing) {
        btnPlayPause.setIconResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        btnPlayPause.setContentDescription(getString(playing ? R.string.reader_pause : R.string.reader_play));
    }

    private void showProgress(int sentenceNumber) {
        txtStatusInfo.setText(getString(R.string.reader_status_sentence, sentenceNumber, sentenceList.size()));
        readingProgress.setMax(Math.max(sentenceList.size(), 1));
        readingProgress.setProgress(sentenceNumber, true);
    }

    private void initTTS() {
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                isTtsConnected = true;
                setupUtteranceListener();
                applyLanguage();
            }
        });
    }

    private void setupUtteranceListener() {
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                runOnUiThread(() -> {
                    highlightSentence(currentSentenceIndex);
                    showProgress(currentSentenceIndex + 1);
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
                            txtStatusInfo.setText(R.string.reader_finished);
                            readingProgress.setProgress(0, false);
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
                    Toast.makeText(ReaderActivity.this,
                            getString(R.string.reader_tts_error, Languages.name(readingLanguage)), Toast.LENGTH_LONG).show();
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
        if (!canSpeak()) return;
        isPlaying = true;
        showPlaying(true);
        speakCurrentSentence();
    }

    private void pauseReading() {
        isPlaying = false;
        showPlaying(false);
        if (tts != null) {
            tts.stop();
        }
    }

    private void speakCurrentSentence() {
        if (currentSentenceIndex < sentenceList.size() && canSpeak()) {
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
        Matcher matcher = Sentences.BREAK.matcher(text);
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

    // Shows the text. A tap starts reading at that sentence; a long press selects text (see setupTapToRead).
    private void setText(String text) {
        fullPageText = text;
        currentSentenceIndex = 0;
        splitSentences(text);

        txtBookText.setTextIsSelectable(true);
        txtBookText.setHighlightColor(ContextCompat.getColor(this, R.color.note_vocab_container));
        noteSpans.clear();
        txtBookText.setText(new SpannableString(text), TextView.BufferType.SPANNABLE);
        scrollView.scrollTo(0, 0);
        showProgress(0);
        loadNotes();
        loadLanguage(text);
        applyPendingJump();
    }

    // Opened from a note or from "continue listening": show that sentence without starting to read.
    private void applyPendingJump() {
        if (sentenceList.isEmpty() || (pendingOffset < 0 && pendingSentence < 0)) return;
        int index = pendingOffset >= 0 ? sentenceIndexAt(pendingOffset)
                : Math.min(pendingSentence, sentenceList.size() - 1);
        pendingOffset = -1;
        pendingSentence = -1;
        currentSentenceIndex = index;
        showProgress(index + 1);
        // The text has not been laid out yet, so scroll once it has.
        txtBookText.post(() -> highlightSentence(index));
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveProgress();
    }

    // Remembers where the reader stopped, so the library can offer to continue.
    private void saveProgress() {
        if (sentenceList.isEmpty()) return;
        final String key = currentDocumentKey();
        final int index = currentSentenceIndex;
        final int count = sentenceList.size();
        dbExecutor.execute(() -> AppDatabase.get(this).bookDao()
                .saveProgress(key, index, count, System.currentTimeMillis()));
    }

    // Tapping a sentence starts reading from it. This is a gesture, not a link, so a long press
    // can still select a single word.
    private void setupTapToRead() {
        GestureDetector tapDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapUp(@NonNull MotionEvent e) {
                Layout layout = txtBookText.getLayout();
                if (txtBookText.hasSelection() || layout == null || sentenceList.isEmpty()) return false;
                int line = layout.getLineForVertical((int) e.getY());
                int offset = layout.getOffsetForHorizontal(line, e.getX());
                currentSentenceIndex = sentenceIndexAt(offset);
                startReading();
                return true;
            }
        });
        txtBookText.setOnTouchListener((v, event) -> {
            tapDetector.onTouchEvent(event);
            return false;
        });
    }

    // The sentence that contains the character offset (or the closest one before it).
    private int sentenceIndexAt(int offset) {
        int index = 0;
        for (int i = 0; i < sentenceStarts.length; i++) {
            if (sentenceStarts[i] <= offset) index = i;
            else break;
        }
        return index;
    }

    // O an okunan cümleyi sarı yapma: only moves one span, so long documents stay fast.
    private void highlightSentence(int targetIndex) {
        if (targetIndex < 0 || targetIndex >= sentenceList.size()) return;
        Spannable text = (Spannable) txtBookText.getText();
        text.removeSpan(highlightSpan);
        text.setSpan(highlightSpan, sentenceStarts[targetIndex], sentenceEnds[targetIndex],
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        bringNoteMarksToFront(text);
        scrollToSentence(sentenceStarts[targetIndex]);
    }

    // The span added last is drawn on top. Notes are re-added after the reading highlight moves, so
    // the colour of a note stays visible inside the sentence being read.
    private void bringNoteMarksToFront(Spannable text) {
        for (Object span : noteSpans.keySet()) {
            int start = text.getSpanStart(span);
            int end = text.getSpanEnd(span);
            if (start < 0 || end < 0) continue;
            text.removeSpan(span);
            text.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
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
        dbExecutor.shutdown();
        if (selectionToolbar != null) {
            selectionToolbar.dismiss();
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }
}