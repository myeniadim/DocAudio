package com.msku.ceng.docaudio.activities;

import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.IBinder;
import android.text.Layout;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.snackbar.Snackbar;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.Book;
import com.msku.ceng.docaudio.data.BookFiles;
import com.msku.ceng.docaudio.data.Chapter;
import com.msku.ceng.docaudio.data.Idea;
import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.data.Store;
import com.msku.ceng.docaudio.fragments.AddNoteSheet;
import com.msku.ceng.docaudio.fragments.ContentsSheet;
import com.msku.ceng.docaudio.fragments.IdeaSheet;
import com.msku.ceng.docaudio.fragments.LanguageSheet;
import com.msku.ceng.docaudio.fragments.SpeedSheet;
import com.msku.ceng.docaudio.fragments.VoiceSheet;
import com.msku.ceng.docaudio.playback.ReadingService;
import com.msku.ceng.docaudio.ui.SelectionToolbar;
import com.msku.ceng.docaudio.util.DocumentText;
import com.msku.ceng.docaudio.util.Documents;
import com.msku.ceng.docaudio.util.Epub;
import com.msku.ceng.docaudio.util.Languages;
import com.msku.ceng.docaudio.util.ReadingSpeed;
import com.msku.ceng.docaudio.util.ReadingVoice;
import com.msku.ceng.docaudio.util.SentenceList;
import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ReaderActivity extends AppCompatActivity implements AddNoteSheet.Host, ReadingService.Listener {

    private TextView txtBookText, txtStatusInfo, txtDocTitle, txtOverline;
    private MaterialButton btnPlayPause;
    private Button btnPrev, btnNext, btnBack;
    private ProgressBar readingProgress;

    // Reads the text aloud and goes on when this screen is closed. Null until it is connected.
    private ReadingService reading;
    private final ServiceConnection readingConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            reading = ((ReadingService.LocalBinder) binder).getService();
            connectReading();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            reading = null;
        }
    };

    private String fullPageText = "";

    // Language the text is read in: the one chosen for this book, or a guess from the text. Null until known.
    private Locale readingLanguage;

    // Extras the library and the Notes tab use to open the reader.
    /** The docKey of the book to show. */
    public static final String EXTRA_DOC_KEY = "docKey";
    /** Character offset to jump to once the text is shown (from a note). */
    public static final String EXTRA_JUMP_OFFSET = "jumpOffset";
    /** Sentence index to continue from once the text is shown (from the library). */
    public static final String EXTRA_RESUME_SENTENCE = "resumeSentence";
    /** Whether to start reading at once (from a chapter). */
    public static final String EXTRA_PLAY = "play";
    // What is kept when the system rebuilds this screen, for example for another theme or text size.
    private static final String STATE_OFFSET = "offset";
    private static final String STATE_SENTENCE = "sentence";
    private static final String STATE_PLAY = "play";
    private int pendingOffset = -1;
    private int pendingSentence = -1;
    private boolean openedFromNote = false;
    // Play was pressed while the document was still loading.
    private boolean playWhenConnected = false;
    private boolean loadFailed = false;
    private MaterialButton btnLanguage, btnSpeed;
    private SelectionToolbar selectionToolbar;

    // See Book.docKey; the notes are stored under it.
    private String documentKey = "";
    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();

    // The colour marks of saved notes in the text and the note each one belongs to, kept so they can be
    // redrawn after the list changes them and so a highlight can be found again.
    private final Map<Object, Note> noteSpans = new LinkedHashMap<>();
    private final ActivityResultLauncher<Intent> notesLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), this::onNotesClosed);

    private List<String> sentenceList = new ArrayList<>();
    private int[] sentenceStarts = new int[0];
    private int[] sentenceEnds = new int[0];
    private int currentSentenceIndex = 0;
    // Empty when the document has no contents.
    private List<Chapter> chapters = Collections.emptyList();

    private ScrollView scrollView;
    // Covers the empty page until the text is there, or says why it can't be shown.
    private View loading;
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
        loading = findViewById(R.id.readerLoading);

        // Görünümleri bağla
        txtBookText = findViewById(R.id.txtBookText);
        txtStatusInfo = findViewById(R.id.txtStatusInfo);
        btnPlayPause = findViewById(R.id.btnPlayPause);
        btnPrev = findViewById(R.id.btnPrev);
        btnNext = findViewById(R.id.btnNext);
        btnBack = findViewById(R.id.btnBack);
        txtDocTitle = findViewById(R.id.txtDocTitle);
        txtOverline = findViewById(R.id.txtOverline);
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
        if (savedInstanceState == null) {
            pendingOffset = getIntent().getIntExtra(EXTRA_JUMP_OFFSET, -1);
            pendingSentence = getIntent().getIntExtra(EXTRA_RESUME_SENTENCE, -1);
            playWhenConnected = getIntent().getBooleanExtra(EXTRA_PLAY, false);
        } else {
            // The reader may have moved on since it was opened, so the intent no longer counts.
            pendingOffset = savedInstanceState.getInt(STATE_OFFSET, -1);
            pendingSentence = savedInstanceState.getInt(STATE_SENTENCE, -1);
            playWhenConnected = savedInstanceState.getBoolean(STATE_PLAY, false);
        }
        openedFromNote = pendingOffset >= 0;
        showPlaying(playWhenConnected);
        findViewById(R.id.btnContents).setOnClickListener(v -> chooseChapter());
        getSupportFragmentManager().setFragmentResultListener(ContentsSheet.REQUEST, this,
                (request, result) -> onChapterChosen(result.getInt(ContentsSheet.RESULT_INDEX)));
        getSupportFragmentManager().setFragmentResultListener(IdeaSheet.REQUEST, this,
                (request, result) -> showMessage(R.string.idea_added));
        btnLanguage.setOnClickListener(v -> chooseLanguage());
        getSupportFragmentManager().setFragmentResultListener(LanguageSheet.REQUEST, this,
                (request, result) -> onLanguageChosen(result.getString(LanguageSheet.RESULT_LANGUAGE, "")));
        btnSpeed = findViewById(R.id.btnSpeed);
        showSpeed();
        btnSpeed.setOnClickListener(v -> chooseSpeed());
        getSupportFragmentManager().setFragmentResultListener(SpeedSheet.REQUEST, this, (request, result) -> {
            showSpeed();
            if (isConnected()) reading.onSpeedChanged();
        });
        findViewById(R.id.btnVoice).setOnClickListener(v -> chooseVoice());
        getSupportFragmentManager().setFragmentResultListener(VoiceSheet.REQUEST, this, (request, result) -> {
            if (isConnected()) reading.onVoiceChanged();
        });

        documentKey = getIntent().getStringExtra(EXTRA_DOC_KEY);
        if (documentKey == null) documentKey = Book.SAMPLE_TURKISH;
        if (!Book.isSample(documentKey)) {
            loadDocument();
        } else {
            boolean isEnglishSample = Book.SAMPLE_ENGLISH.equals(documentKey);
            txtDocTitle.setText(isEnglishSample ? R.string.library_sample_english : R.string.library_sample_turkish);
            String text = getString(isEnglishSample ? R.string.reader_sample_english : R.string.reader_sample_turkish);
            setText(text, SentenceList.of(text, Collections.emptyList()), Collections.emptyList());
        }

        bindService(new Intent(this, ReadingService.class), readingConnection, BIND_AUTO_CREATE);

        // Buton tıklamaları
        btnPlayPause.setOnClickListener(v -> togglePlayPause());

        btnNext.setOnClickListener(v -> {
            if (isConnected()) reading.next();
        });

        btnPrev.setOnClickListener(v -> {
            if (isConnected()) reading.previous();
        });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        // Until the text is there, the place to go to is still waiting.
        outState.putInt(STATE_OFFSET, pendingOffset);
        outState.putInt(STATE_SENTENCE, sentenceList.isEmpty() ? pendingSentence : currentSentenceIndex);
        outState.putBoolean(STATE_PLAY, playWhenConnected);
    }

    private String currentDocumentKey() {
        return documentKey;
    }

    // A highlight is saved straight away; the other actions open a sheet.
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

        if (action == SelectionToolbar.Action.MAP) {
            Idea idea = new Idea();
            idea.docKey = currentDocumentKey();
            idea.startOffset = start;
            idea.quote = quotedSentence;
            IdeaSheet.forIdea(idea).showOnce(getSupportFragmentManager());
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
        for (Note note : removed) Store.get(this).deleteNote(note);
        showMessage(R.string.highlight_removed);
    }

    @Override
    public void onNoteReady(Note note) {
        saveNote(note);
    }

    private void saveNote(Note note) {
        Store.get(this).addNote(note);
        applyNote(note);
        showMessage(R.string.note_saved);
    }

    // Back from the notes list: redraw the marks (notes may have been deleted) and jump to a chosen note.
    private void onNotesClosed(ActivityResult result) {
        if (sentenceList.isEmpty()) {
            onNotesClosedEarly(result.getResultCode() == RESULT_OK ? result.getData() : null);
            return;
        }
        Spannable text = (Spannable) txtBookText.getText();
        for (Object span : noteSpans.keySet()) text.removeSpan(span);
        noteSpans.clear();
        loadNotes();
        Intent data = result.getData();
        if (result.getResultCode() == RESULT_OK && data != null && data.hasExtra(NotesActivity.EXTRA_OFFSET)) {
            goToSentence(sentenceIndexAt(data.getIntExtra(NotesActivity.EXTRA_OFFSET, 0)));
            // From the mind map: listen from there.
            if (data.getBooleanExtra(EXTRA_PLAY, false)) {
                if (isConnected()) reading.play();
                else playWhenConnected = true;
            }
        }
    }

    // The text is not there yet (or never will be): go to the chosen note once it is.
    private void onNotesClosedEarly(@Nullable Intent data) {
        if (loadFailed || data == null || !data.hasExtra(NotesActivity.EXTRA_OFFSET)) return;
        pendingOffset = data.getIntExtra(NotesActivity.EXTRA_OFFSET, 0);
        openedFromNote = true;
        if (data.getBooleanExtra(EXTRA_PLAY, false)) {
            playWhenConnected = true;
            showPlaying(true);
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
            List<Note> notes = Store.get(this).notes(key);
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
            Book book = Store.get(this).book(documentKey);
            String saved = book == null ? null : book.language;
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
        btnLanguage.setVisibility(View.VISIBLE);
        btnLanguage.setText(language.toLanguageTag().toUpperCase(Locale.ROOT));
        btnLanguage.setContentDescription(getString(R.string.reader_language_description, Languages.name(language)));
        if (isConnected()) reading.setLanguage(language);
    }

    // Offers the languages the phone has a voice for.
    private void chooseLanguage() {
        if (reading == null || readingLanguage == null
                || getSupportFragmentManager().findFragmentByTag("language") != null) return;
        pauseReading();
        LanguageSheet.forReading(this, reading.availableLanguages(), readingLanguage).show(getSupportFragmentManager(), "language");
    }

    private void onLanguageChosen(String tag) {
        pauseReading();
        setReadingLanguage(Locale.forLanguageTag(tag));
        Store.get(this).setLanguage(documentKey, tag);
    }

    // Reading goes on until a chapter is chosen.
    private void chooseChapter() {
        if (chapters.isEmpty() || getSupportFragmentManager().findFragmentByTag("contents") != null) return;
        ContentsSheet.newInstance(chapters, Chapter.indexAt(chapters, currentSentenceIndex))
                .show(getSupportFragmentManager(), "contents");
    }

    // Like a tap on a sentence: reads from there.
    private void onChapterChosen(int index) {
        if (index >= chapters.size()) return;
        goToSentence(chapters.get(index).sentenceIndex);
        if (isConnected()) reading.play();
    }

    private void showSpeed() {
        String speed = ReadingSpeed.label(ReadingSpeed.get(this));
        btnSpeed.setText(speed);
        btnSpeed.setContentDescription(getString(R.string.speed_description, speed));
    }

    // Reading goes on meanwhile, so the new speed can be heard at once.
    private void chooseSpeed() {
        if (getSupportFragmentManager().findFragmentByTag("speed") != null) return;
        new SpeedSheet().show(getSupportFragmentManager(), "speed");
    }

    // Reading goes on until a voice is tried; the sheet takes the sound then.
    private void chooseVoice() {
        if (readingLanguage == null || sentenceList.isEmpty()
                || getSupportFragmentManager().findFragmentByTag("voice") != null) return;
        VoiceSheet.newInstance(readingLanguage, ReadingVoice.sample(sentenceList, currentSentenceIndex))
                .show(getSupportFragmentManager(), "voice");
    }

    private void showPlaying(boolean playing) {
        btnPlayPause.setIconResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);
        btnPlayPause.setContentDescription(getString(playing ? R.string.reader_pause : R.string.reader_play));
    }

    private void showProgress(int sentenceNumber) {
        txtStatusInfo.setText(getString(R.string.reader_status_sentence, sentenceNumber, sentenceList.size()));
        readingProgress.setMax(Math.max(sentenceList.size(), 1));
        readingProgress.setProgress(sentenceNumber, true);
        int chapter = Chapter.indexAt(chapters, sentenceNumber - 1);
        txtOverline.setText(chapter < 0 ? getString(R.string.reader_overline)
                : getString(R.string.reader_overline_chapter, chapter + 1));
    }

    // Hands the text to the reading service, or picks up a reading of the same document that is going on.
    // Called when the service connects and when the text is ready, whichever comes last does the work.
    private void connectReading() {
        if (reading == null || sentenceList.isEmpty()) return;
        reading.setListener(this);
        if (reading.isOpen(documentKey)) {
            if (openedFromNote) {
                reading.pause();
                reading.seekTo(currentSentenceIndex);
                openedFromNote = false;
            } else {
                currentSentenceIndex = reading.getIndex();
                showProgress(currentSentenceIndex + 1);
                // The text may not have been laid out yet, so scroll once it has.
                txtBookText.post(() -> highlightSentence(currentSentenceIndex));
            }
        } else {
            reading.open(documentKey, txtDocTitle.getText().toString(), sentenceList, currentSentenceIndex);
        }
        if (readingLanguage != null) reading.setLanguage(readingLanguage);
        showPlaying(reading.isPlaying());
        if (playWhenConnected) reading.play();
        playWhenConnected = false;
    }

    @Override
    public void onSentenceChanged(int index) {
        currentSentenceIndex = index;
        highlightSentence(index);
        showProgress(index + 1);
    }

    @Override
    public void onPlayingChanged(boolean playing) {
        showPlaying(playing);
        if (playing) onSentenceChanged(currentSentenceIndex);
    }

    @Override
    public void onFinished() {
        currentSentenceIndex = 0;
        clearHighlight();
        txtStatusInfo.setText(R.string.reader_finished);
        readingProgress.setProgress(readingProgress.getMax(), false);
    }

    @Override
    public void onVoiceMissing(Locale language) {
        Toast.makeText(this, getString(R.string.reader_language_missing, Languages.name(language)),
                Toast.LENGTH_LONG).show();
    }

    @Override
    public void onSpeechFailed(Locale language) {
        Toast.makeText(this, getString(R.string.reader_tts_error, Languages.name(language)),
                Toast.LENGTH_LONG).show();
    }

    private void togglePlayPause() {
        if (!isConnected()) {
            playWhenConnected = !playWhenConnected;
            showPlaying(playWhenConnected);
        } else if (reading.isPlaying()) {
            reading.pause();
        } else {
            reading.play();
        }
    }

    private void pauseReading() {
        if (isConnected()) reading.pause();
    }

    // Until this document is handed over, the service may still be reading another one.
    private boolean isConnected() {
        return reading != null && reading.isOpen(documentKey);
    }

    // Moves without starting to read. The service keeps the position.
    private void goToSentence(int index) {
        if (isConnected()) reading.seekTo(index);
        else onSentenceChanged(index);
    }

    private void loadDocument() {
        txtStatusInfo.setText(R.string.reader_loading);
        showLoading(R.string.reader_opening, null);
        loader.execute(() -> {
            Book book = Store.get(this).book(documentKey);
            if (book != null) runOnUiThread(() -> txtDocTitle.setText(book.title));
            File file = BookFiles.find(this, documentKey);
            if (book == null || file == null) {
                runOnUiThread(() -> showLoadError(R.string.reader_file_missing));
                return;
            }
            DocumentText document;
            try {
                document = Documents.read(this, file, book.kind,
                        BookFiles.recognizedText(this, documentKey),
                        (page, count) -> runOnUiThread(() -> showRecognizing(page, count)));
            } catch (InterruptedIOException e) {
                // The reader was closed while a scan was being recognized.
                return;
            } catch (Epub.ProtectedException e) {
                runOnUiThread(() -> showLoadError(R.string.reader_protected));
                return;
            } catch (IOException | RuntimeException e) {
                runOnUiThread(() -> showLoadError(R.string.reader_load_failed));
                return;
            }
            // Slow for a long book. Done here, so the loading screen keeps moving.
            final SentenceList sentences = SentenceList.of(document.text, document.chapters);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                txtStatusInfo.setKeepScreenOn(false);
                if (document.text.isEmpty()) {
                    showLoadError(R.string.reader_empty_document);
                } else {
                    setText(document.text, sentences, document.chapters);
                    saveChapters();
                    // Once the text has been laid out, which takes a moment for a long book.
                    txtBookText.post(this::hideLoading);
                }
            });
        });
    }

    // Recognizing a scan can take minutes, so the screen stays on.
    private void showRecognizing(int page, int count) {
        txtStatusInfo.setKeepScreenOn(true);
        showLoading(R.string.reader_scanned, getString(R.string.reader_recognizing, page, count));
        LinearProgressIndicator progress = loading.findViewById(R.id.loadingProgress);
        progress.setVisibility(View.VISIBLE);
        progress.setMax(count);
        progress.setProgress(page, true);
    }

    // Takes the whole screen below the title: there is nothing to listen to yet.
    private void showLoading(int titleRes, String message) {
        loading.setVisibility(View.VISIBLE);
        findViewById(R.id.playerWrap).setVisibility(View.INVISIBLE);
        ((TextView) loading.findViewById(R.id.loadingTitle)).setText(titleRes);
        TextView text = loading.findViewById(R.id.loadingMessage);
        text.setText(message);
        text.setVisibility(message == null ? View.GONE : View.VISIBLE);
    }

    private void hideLoading() {
        loading.setVisibility(View.GONE);
        findViewById(R.id.playerWrap).setVisibility(View.VISIBLE);
    }

    // For the book's own screen, which does not open the document itself.
    private void saveChapters() {
        final List<Chapter> found = chapters;
        dbExecutor.execute(() -> Store.get(this).setChapters(documentKey, found));
    }

    private void showLoadError(int messageRes) {
        loadFailed = true;
        playWhenConnected = false;
        showPlaying(false);
        txtStatusInfo.setKeepScreenOn(false);
        txtStatusInfo.setText("");
        showLoading(R.string.reader_not_opened, getString(messageRes));
        loading.findViewById(R.id.loadingSpinner).setVisibility(View.GONE);
        loading.findViewById(R.id.loadingProgress).setVisibility(View.GONE);
    }

    // Shows the text. A tap starts reading at that sentence; a long press selects text (see setupTapToRead).
    private void setText(String text, SentenceList sentences, List<Chapter> chapters) {
        fullPageText = text;
        this.chapters = chapters;
        findViewById(R.id.btnContents).setVisibility(chapters.isEmpty() ? View.GONE : View.VISIBLE);
        currentSentenceIndex = 0;
        sentenceList = sentences.sentences;
        sentenceStarts = sentences.starts;
        sentenceEnds = sentences.ends;

        txtBookText.setTextIsSelectable(true);
        txtBookText.setHighlightColor(ContextCompat.getColor(this, R.color.note_vocab_container));
        noteSpans.clear();
        txtBookText.setText(new SpannableString(text), TextView.BufferType.SPANNABLE);
        scrollView.scrollTo(0, 0);
        showProgress(1);
        loadNotes();
        loadLanguage(text);
        applyPendingJump();
        connectReading();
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
        Store.get(this).saveProgress(documentKey, currentSentenceIndex, sentenceList.size());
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
                goToSentence(sentenceIndexAt(offset));
                if (isConnected()) reading.play();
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
        if (reading != null && !isChangingConfigurations()) reading.onReaderClosed(this);
        unbindService(readingConnection);
        super.onDestroy();
    }
}