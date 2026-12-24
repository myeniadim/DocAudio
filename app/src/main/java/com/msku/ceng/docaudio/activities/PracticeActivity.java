package com.msku.ceng.docaudio.activities;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.AppDatabase;
import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.util.Leitner;
import com.msku.ceng.docaudio.util.PracticeSession;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A practice round: shows the cards one by one, lets the user rate them and then shows the result. */
public class PracticeActivity extends AppCompatActivity {

    /** Note.TYPE_WORD or Note.TYPE_QUESTION to practice only those cards; leave it out for both. */
    public static final String EXTRA_TYPE = "type";
    /** The docKey of a book to practice only its cards; leave it out for every book. */
    public static final String EXTRA_DOC_KEY = "docKey";
    /** True to practice every card, also the ones that are not due yet. */
    public static final String EXTRA_ALL_CARDS = "allCards";

    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private PracticeSession session;

    private View headerCard, headerResult, cardWrap, card, cardPrompt, cardQuoteRow, cardBack, result;
    private View actionsFront, actionsRate, actionsResult;
    private LinearProgressIndicator progress;
    private ScrollView scroll;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_practice);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.practiceRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        headerCard = findViewById(R.id.headerCard);
        headerResult = findViewById(R.id.headerResult);
        cardWrap = findViewById(R.id.cardWrap);
        card = findViewById(R.id.card);
        cardPrompt = findViewById(R.id.cardPrompt);
        cardQuoteRow = findViewById(R.id.cardQuoteRow);
        cardBack = findViewById(R.id.cardBack);
        result = findViewById(R.id.result);
        actionsFront = findViewById(R.id.actionsFront);
        actionsRate = findViewById(R.id.actionsRate);
        actionsResult = findViewById(R.id.actionsResult);
        progress = findViewById(R.id.practiceProgress);
        scroll = findViewById(R.id.practiceScroll);

        // Every rating is saved at once, so closing in the middle loses nothing.
        findViewById(R.id.btnPracticeClose).setOnClickListener(v -> finish());
        findViewById(R.id.btnDone).setOnClickListener(v -> finish());
        findViewById(R.id.btnShowAnswer).setOnClickListener(v -> {
            session.showAnswer();
            render();
        });
        findViewById(R.id.btnSkip).setOnClickListener(v -> {
            session.skip();
            render();
        });
        findViewById(R.id.gradeMissed).setOnClickListener(v -> rate(Leitner.Rating.MISSED));
        findViewById(R.id.gradeAlmost).setOnClickListener(v -> rate(Leitner.Rating.ALMOST));
        findViewById(R.id.gradeGotIt).setOnClickListener(v -> rate(Leitner.Rating.GOT_IT));
        findViewById(R.id.btnMissed).setOnClickListener(v -> {
            session.start(session.missedCards());
            render();
        });

        session = new ViewModelProvider(this).get(PracticeSession.class);
        if (session.isStarted()) {
            render();
        } else {
            loadCards();
        }
    }

    private void loadCards() {
        final String type = getIntent().getStringExtra(EXTRA_TYPE);
        final String docKey = getIntent().getStringExtra(EXTRA_DOC_KEY);
        final boolean allCards = getIntent().getBooleanExtra(EXTRA_ALL_CARDS, false);
        dbExecutor.execute(() -> {
            long now = System.currentTimeMillis();
            List<Note> cards = new ArrayList<>();
            for (Note note : AppDatabase.get(this).noteDao().practiceNotes()) {
                boolean wanted = (type == null || type.equals(note.type))
                        && (docKey == null || docKey.equals(note.docKey));
                if (wanted && (allCards || Leitner.isDue(note.practiceDueAt, now))) cards.add(note);
            }
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                session.start(cards);
                render();
            });
        });
    }

    private void rate(Leitner.Rating rating) {
        if (session.isFinished() || !session.isAnswerShown()) return;
        Note changed = session.rate(rating, System.currentTimeMillis(), ZoneId.systemDefault());
        if (changed != null) {
            final long id = changed.id;
            final int box = changed.practiceBox;
            final long dueAt = changed.practiceDueAt;
            dbExecutor.execute(() -> AppDatabase.get(this).noteDao().schedulePractice(id, box, dueAt));
        }
        render();
    }

    private void render() {
        boolean finished = session.isFinished();
        if (finished && session.results().isEmpty()) {
            // Every card was skipped (or there was none), so there is no result to show.
            finish();
            return;
        }
        boolean answerShown = !finished && session.isAnswerShown();
        show(headerCard, !finished);
        show(cardWrap, !finished);
        show(headerResult, finished);
        show(result, finished);
        show(actionsFront, !finished && !answerShown);
        show(actionsRate, answerShown);
        show(actionsResult, finished);
        scroll.scrollTo(0, 0);
        if (finished) {
            showResult();
        } else {
            showCard(session.current(), answerShown);
        }
    }

    private void showCard(Note note, boolean answerShown) {
        boolean word = Note.TYPE_WORD.equals(note.type);
        progress.setMax(session.size());
        progress.setProgress(session.position());
        setText(R.id.practicePosition, getString(R.string.practice_position, session.position() + 1, session.size()));

        card.setBackgroundResource(word ? R.drawable.bg_card_word : R.drawable.bg_card_question);
        showIcon(findViewById(R.id.cardIcon), word);
        TextView type = findViewById(R.id.cardType);
        type.setText(word ? R.string.notes_type_word : R.string.notes_type_question);
        type.setTextColor(ContextCompat.getColor(this, word ? R.color.note_vocab : R.color.note_question));
        boolean hasSource = note.docTitle != null && !note.docTitle.isEmpty();
        setText(R.id.cardSource, hasSource ? getString(R.string.practice_from, note.docTitle) : "");

        TextView front = findViewById(R.id.cardFront);
        front.setText(note.title);
        front.setTextSize(word ? 34 : 24);
        show(cardPrompt, word && !answerShown);
        show(cardQuoteRow, !answerShown && note.sentence != null && !note.sentence.isEmpty());
        setText(R.id.cardQuote, "“" + note.sentence + "”");

        show(cardBack, answerShown);
        boolean hasAnswer = note.body != null && !note.body.isEmpty();
        setText(R.id.cardAnswer, hasAnswer ? note.body
                : getString(word ? R.string.practice_no_meaning : R.string.practice_no_answer));
        showHint(R.id.gradeMissedHint, note, Leitner.Rating.MISSED);
        showHint(R.id.gradeAlmostHint, note, Leitner.Rating.ALMOST);
        showHint(R.id.gradeGotItHint, note, Leitner.Rating.GOT_IT);
    }

    // When the card would come back. Left out for a card that is not due, because its day stays the same.
    private void showHint(int viewId, Note note, Leitner.Rating rating) {
        int days = Leitner.daysFor(Leitner.nextBox(note.practiceBox, rating));
        setText(viewId, getResources().getQuantityString(R.plurals.practice_again_days, days, days));
        show(findViewById(viewId), Leitner.isDue(note.practiceDueAt, System.currentTimeMillis()));
    }

    private void showResult() {
        List<PracticeSession.Result> results = session.results();
        int missed = session.missedCards().size();
        int recalled = results.size() - missed;
        setText(R.id.resultOverline, getString(recalled * 2 >= results.size()
                ? R.string.practice_nice_work : R.string.practice_keep_going));
        setText(R.id.resultScore, getString(R.string.practice_recalled, recalled, results.size()));
        setText(R.id.btnMissed, getString(R.string.practice_again_missed, missed));
        show(findViewById(R.id.btnMissedWrap), missed > 0);

        ViewGroup list = findViewById(R.id.resultList);
        list.removeAllViews();
        for (PracticeSession.Result item : results) {
            View row = LayoutInflater.from(this).inflate(R.layout.item_practice_result, list, false);
            showIcon(row.findViewById(R.id.resultIcon), Note.TYPE_WORD.equals(item.note.type));
            ((TextView) row.findViewById(R.id.resultTitle)).setText(item.note.title);
            int days = Leitner.daysUntil(item.note.practiceDueAt, System.currentTimeMillis(), ZoneId.systemDefault());
            ((TextView) row.findViewById(R.id.resultAgain)).setText(days <= 1
                    ? getString(R.string.practice_again_tomorrow)
                    : getResources().getQuantityString(R.plurals.practice_again_days, days, days));
            showRating(row.findViewById(R.id.resultRating), item.rating);
            list.addView(row);
        }
    }

    private void showRating(TextView view, Leitner.Rating rating) {
        switch (rating) {
            case MISSED:
                view.setText(R.string.practice_missed);
                view.setBackgroundResource(R.drawable.bg_grade_missed);
                view.setTextColor(ContextCompat.getColor(this, R.color.status_error));
                break;
            case ALMOST:
                view.setText(R.string.practice_almost);
                view.setBackgroundResource(R.drawable.bg_grade_almost);
                view.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
                break;
            default:
                view.setText(R.string.practice_got_it);
                view.setBackgroundResource(R.drawable.bg_grade_got_it);
                view.setTextColor(ContextCompat.getColor(this, R.color.note_text));
                break;
        }
    }

    private void showIcon(ImageView view, boolean word) {
        view.setImageResource(word ? R.drawable.ic_word : R.drawable.ic_question);
        view.setBackgroundResource(word ? R.drawable.bg_chip_word : R.drawable.bg_chip_question);
    }

    private void setText(int viewId, String text) {
        ((TextView) findViewById(viewId)).setText(text);
    }

    private static void show(View view, boolean visible) {
        view.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    @Override
    protected void onDestroy() {
        dbExecutor.shutdown();
        super.onDestroy();
    }
}
