package com.msku.ceng.docaudio.fragments;

import android.Manifest;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.AnimationUtils;
import android.graphics.Typeface;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.ai.WordTranslator;
import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.ui.Dictation;
import com.msku.ceng.docaudio.util.Languages;

import java.util.Locale;

/** Bottom sheet for creating a text, word or question note from the selected text. */
public class AddNoteSheet extends BottomSheetDialogFragment {

    /** The activity that shows the sheet receives the finished note. */
    public interface Host {
        void onNoteReady(Note note);
    }

    private static final String ARG_DOC_KEY = "docKey";
    private static final String ARG_DOC_TITLE = "docTitle";
    private static final String ARG_TYPE = "type";
    private static final String ARG_START = "start";
    private static final String ARG_END = "end";
    private static final String ARG_QUOTE = "quote";
    private static final String ARG_SENTENCE = "sentence";
    private static final String ARG_SENTENCE_NUMBER = "sentenceNumber";
    private static final String ARG_MARK_START = "markStart";
    private static final String ARG_MARK_END = "markEnd";
    private static final String ARG_PREVIOUS = "previous";
    private static final String ARG_NEXT = "next";

    private static final String PREFS = "docaudio_prefs";
    private static final String PREF_AI_ALLOWED = "ai_allowed";

    private String type;
    private View tabText, tabWord, tabQuestion, groupText, groupWord, groupQuestion, practiceRow, quoteBar;
    private TextView sheetOverline;
    private EditText inputNote, inputWord, inputMeaning, inputQuestion, inputAnswer;
    private MaterialSwitch switchPractice;
    private View btnSave;

    // AI translation of the word (word notes only)
    private View btnTranslate, aiNote;
    private ImageView translateIcon;
    private TextView translateLabel;
    private CharSequence meaningBeforeAi = "";
    private boolean translating = false;

    // The notes are kept in a language the user speaks, whatever language the document is in.
    private Locale noteLanguage;

    private Dictation dictation;
    private Dictation.Field askedField;
    private View readingPausedRow, micBanner;
    private final ActivityResultLauncher<String> askForMic = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), this::onMicAnswer);

    /**
     * @param noteType   one of the Note.TYPE_* values (TEXT, WORD or QUESTION) to start with
     * @param sentence   the sentence the selection sits in
     * @param markStart  where the selection starts inside the sentence (or -1 when it spans sentences)
     * @param previous   the sentence before the selected one (context for the AI translation, may be empty)
     * @param next       the sentence after the selected one (may be empty)
     */
    public static AddNoteSheet newInstance(String docKey, String docTitle, String noteType, int start, int end,
                                           String quote, String sentence, int sentenceNumber,
                                           int markStart, int markEnd, String previous, String next) {
        Bundle args = new Bundle();
        args.putString(ARG_DOC_KEY, docKey);
        args.putString(ARG_DOC_TITLE, docTitle);
        args.putString(ARG_TYPE, noteType);
        args.putInt(ARG_START, start);
        args.putInt(ARG_END, end);
        args.putString(ARG_QUOTE, quote);
        args.putString(ARG_SENTENCE, sentence);
        args.putInt(ARG_SENTENCE_NUMBER, sentenceNumber);
        args.putInt(ARG_MARK_START, markStart);
        args.putInt(ARG_MARK_END, markEnd);
        args.putString(ARG_PREVIOUS, previous);
        args.putString(ARG_NEXT, next);
        AddNoteSheet sheet = new AddNoteSheet();
        sheet.setArguments(args);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.sheet_add_note, container, false);
        Bundle args = requireArguments();

        sheetOverline = view.findViewById(R.id.sheetOverline);
        quoteBar = view.findViewById(R.id.quoteBar);
        tabText = view.findViewById(R.id.tabText);
        tabWord = view.findViewById(R.id.tabWord);
        tabQuestion = view.findViewById(R.id.tabQuestion);
        groupText = view.findViewById(R.id.groupText);
        groupWord = view.findViewById(R.id.groupWord);
        groupQuestion = view.findViewById(R.id.groupQuestion);
        practiceRow = view.findViewById(R.id.practiceRow);
        inputNote = view.findViewById(R.id.inputNote);
        inputWord = view.findViewById(R.id.inputWord);
        inputMeaning = view.findViewById(R.id.inputMeaning);
        inputQuestion = view.findViewById(R.id.inputQuestion);
        inputAnswer = view.findViewById(R.id.inputAnswer);
        switchPractice = view.findViewById(R.id.switchPractice);
        btnSave = view.findViewById(R.id.btnSave);
        btnTranslate = view.findViewById(R.id.btnTranslate);
        translateIcon = view.findViewById(R.id.translateIcon);
        translateLabel = view.findViewById(R.id.translateLabel);
        aiNote = view.findViewById(R.id.aiNote);

        btnTranslate.setOnClickListener(v -> onTranslateClicked());
        view.findViewById(R.id.btnUndo).setOnClickListener(v -> {
            inputMeaning.setText(meaningBeforeAi);
            aiNote.setVisibility(View.GONE);
            showTranslateState(TranslateState.IDLE);
        });

        ((TextView) view.findViewById(R.id.sheetTitle)).setText(
                getString(R.string.sheet_title, args.getInt(ARG_SENTENCE_NUMBER)));
        showQuote(view.findViewById(R.id.quoteText), args);

        // The word field starts with the selected text, trimmed of surrounding punctuation.
        inputWord.setText(trimPunctuation(args.getString(ARG_QUOTE, "")));

        view.findViewById(R.id.btnClose).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.btnCancel).setOnClickListener(v -> dismiss());
        btnSave.setOnClickListener(v -> save());
        tabText.setOnClickListener(v -> selectType(Note.TYPE_TEXT));
        tabWord.setOnClickListener(v -> selectType(Note.TYPE_WORD));
        tabQuestion.setOnClickListener(v -> selectType(Note.TYPE_QUESTION));

        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                updateSaveEnabled();
            }
        };
        inputNote.addTextChangedListener(watcher);
        inputWord.addTextChangedListener(watcher);
        inputQuestion.addTextChangedListener(watcher);

        noteLanguage = Languages.forNotes(requireContext());
        showTranslateState(TranslateState.IDLE);
        setUpDictation(view);
        setUpNoteLanguage(view.findViewById(R.id.btnNoteLanguage));

        selectType(args.getString(ARG_TYPE, Note.TYPE_TEXT));
        return view;
    }

    // Someone who speaks more than one language can switch: dictation and the translation follow.
    private void setUpNoteLanguage(TextView button) {
        button.setVisibility(Languages.spoken(requireContext()).size() > 1 ? View.VISIBLE : View.GONE);
        showNoteLanguage(button);
        button.setOnClickListener(v -> {
            if (translating) return;
            noteLanguage = Languages.nextForNotes(requireContext());
            dictation.setLanguage(noteLanguage);
            showTranslateState(TranslateState.IDLE);
            showNoteLanguage(button);
        });
    }

    private void showNoteLanguage(TextView button) {
        button.setText(noteLanguage.toLanguageTag().toUpperCase(Locale.ROOT));
        button.setContentDescription(getString(R.string.sheet_note_language, Languages.name(noteLanguage)));
    }

    private void setUpDictation(View view) {
        readingPausedRow = view.findViewById(R.id.readingPausedRow);
        micBanner = view.findViewById(R.id.micBanner);
        view.findViewById(R.id.btnMicSettings).setOnClickListener(v -> startActivity(
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", requireContext().getPackageName(), null))));

        dictation = new Dictation(requireContext(), noteLanguage, new Dictation.Listener() {
            @Override
            public void onListeningChanged(boolean listening) {
                readingPausedRow.setVisibility(listening ? View.VISIBLE : View.GONE);
            }

            @Override
            public void onPermissionMissing() {
                showMicOff(true);
            }
        });
        addDictationField(view, inputNote, R.id.micNote, R.id.statusNote);
        addDictationField(view, inputMeaning, R.id.micMeaning, R.id.statusMeaning);
        addDictationField(view, inputQuestion, R.id.micQuestion, R.id.statusQuestion);
        addDictationField(view, inputAnswer, R.id.micAnswer, R.id.statusAnswer);
    }

    private void addDictationField(View view, EditText input, int micId, int statusId) {
        ImageButton mic = view.findViewById(micId);
        Dictation.Field field = new Dictation.Field(input, mic, view.findViewById(statusId));
        dictation.addField(field);
        mic.setOnClickListener(v -> {
            if (dictation.isListening(field)) {
                dictation.stop();
            } else if (hasMicPermission()) {
                dictation.start(field);
            } else {
                askedField = field;
                askForMic.launch(Manifest.permission.RECORD_AUDIO);
            }
        });
    }

    private boolean hasMicPermission() {
        return ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void onMicAnswer(boolean granted) {
        showMicOff(!granted);
        if (granted && askedField != null) dictation.start(askedField);
        askedField = null;
    }

    private void showMicOff(boolean off) {
        dictation.showMicOff(off);
        micBanner.setVisibility(off ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onResume() {
        super.onResume();
        // The permission may have been given in the settings.
        if (micBanner.getVisibility() == View.VISIBLE && hasMicPermission()) showMicOff(false);
    }

    @Override
    public void onStop() {
        dictation.cancel();
        super.onStop();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = (BottomSheetDialog) super.onCreateDialog(savedInstanceState);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.getWindow().setDimAmount(0.32f);
        dialog.setOnShowListener(d -> {
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                sheet.setBackgroundResource(R.drawable.bg_sheet);
                BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
                behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
                behavior.setSkipCollapsed(true);
            }
        });
        return dialog;
    }

    private enum TranslateState { IDLE, LOADING, DONE }

    // First use asks once before any text is sent to the AI service.
    private void onTranslateClicked() {
        if (translating) return;
        if (!WordTranslator.isConfigured()) {
            Toast.makeText(requireContext(), R.string.ai_no_key, Toast.LENGTH_LONG).show();
            return;
        }
        SharedPreferences prefs = requireContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (prefs.getBoolean(PREF_AI_ALLOWED, false)) {
            translateWord();
            return;
        }
        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_ai_consent, null);
        AlertDialog dialog = new AlertDialog.Builder(requireContext()).setView(dialogView).create();
        dialog.getWindow().setBackgroundDrawableResource(R.drawable.bg_dialog);
        dialogView.findViewById(R.id.consentNotNow).setOnClickListener(v -> dialog.dismiss());
        dialogView.findViewById(R.id.consentAllow).setOnClickListener(v -> {
            prefs.edit().putBoolean(PREF_AI_ALLOWED, true).apply();
            dialog.dismiss();
            translateWord();
        });
        dialog.show();
    }

    private void translateWord() {
        String word = inputWord.getText().toString().trim();
        if (word.isEmpty()) return;
        Bundle args = requireArguments();
        translating = true;
        meaningBeforeAi = inputMeaning.getText();
        inputMeaning.setHint(R.string.sheet_translating_hint);
        showTranslateState(TranslateState.LOADING);
        WordTranslator.translate(word, args.getString(ARG_PREVIOUS, ""), args.getString(ARG_SENTENCE, ""),
                args.getString(ARG_NEXT, ""), Languages.name(noteLanguage), new WordTranslator.Callback() {
                    @Override
                    public void onResult(String translation) {
                        if (!isAdded()) return;
                        translating = false;
                        inputMeaning.setHint(R.string.sheet_hint_meaning);
                        inputMeaning.setText(translation);
                        aiNote.setVisibility(View.VISIBLE);
                        showTranslateState(TranslateState.DONE);
                    }

                    @Override
                    public void onError(WordTranslator.Error error) {
                        if (!isAdded()) return;
                        translating = false;
                        inputMeaning.setHint(R.string.sheet_hint_meaning);
                        showTranslateState(TranslateState.IDLE);
                        Toast.makeText(requireContext(),
                                error == WordTranslator.Error.NO_KEY ? R.string.ai_no_key : R.string.ai_failed,
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    private void showTranslateState(TranslateState state) {
        boolean loading = state == TranslateState.LOADING;
        btnTranslate.setBackgroundResource(loading ? R.drawable.bg_ai_button_busy : R.drawable.bg_ai_button);
        translateIcon.setImageResource(loading ? R.drawable.ic_spinner : R.drawable.ic_sparkle);
        if (loading) translateIcon.startAnimation(AnimationUtils.loadAnimation(requireContext(), R.anim.spin));
        else translateIcon.clearAnimation();
        translateLabel.setText(loading ? getString(R.string.sheet_translating)
                : state == TranslateState.DONE ? getString(R.string.sheet_translate_again)
                : getString(R.string.sheet_translate, Languages.name(noteLanguage)));
        translateLabel.setTextColor(ContextCompat.getColor(requireContext(),
                loading ? R.color.text_secondary : R.color.text_primary));
    }

    // Shows the sentence in quotes with the selected part in bold.
    private void showQuote(TextView target, Bundle args) {
        String sentence = args.getString(ARG_SENTENCE, "");
        int markStart = args.getInt(ARG_MARK_START);
        int markEnd = args.getInt(ARG_MARK_END);
        String quoted = "“" + sentence + "”";
        SpannableString spannable = new SpannableString(quoted);
        if (markStart >= 0 && markEnd > markStart && markEnd <= sentence.length()) {
            spannable.setSpan(new StyleSpan(Typeface.BOLD), markStart + 1, markEnd + 1,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        target.setText(spannable);
    }

    private void selectType(String newType) {
        dictation.cancel();
        type = newType;
        boolean isText = Note.TYPE_TEXT.equals(type);
        boolean isWord = Note.TYPE_WORD.equals(type);
        boolean isQuestion = Note.TYPE_QUESTION.equals(type);

        tabText.setBackgroundResource(isText ? R.drawable.bg_tab_text : R.drawable.bg_tab_unselected);
        tabWord.setBackgroundResource(isWord ? R.drawable.bg_tab_word : R.drawable.bg_tab_unselected);
        tabQuestion.setBackgroundResource(isQuestion ? R.drawable.bg_tab_question : R.drawable.bg_tab_unselected);
        groupText.setVisibility(isText ? View.VISIBLE : View.GONE);
        groupWord.setVisibility(isWord ? View.VISIBLE : View.GONE);
        groupQuestion.setVisibility(isQuestion ? View.VISIBLE : View.GONE);
        practiceRow.setVisibility(isText ? View.GONE : View.VISIBLE);

        int overline = isWord ? R.string.sheet_new_word : isQuestion ? R.string.sheet_new_question : R.string.sheet_new_note;
        int barColor = isWord ? R.color.note_vocab : isQuestion ? R.color.note_question : R.color.note_text;
        sheetOverline.setText(overline);
        quoteBar.setBackgroundColor(ContextCompat.getColor(requireContext(), barColor));
        updateSaveEnabled();
    }

    private void updateSaveEnabled() {
        boolean ready;
        if (Note.TYPE_WORD.equals(type)) {
            ready = !inputWord.getText().toString().trim().isEmpty();
        } else if (Note.TYPE_QUESTION.equals(type)) {
            ready = !inputQuestion.getText().toString().trim().isEmpty();
        } else {
            ready = !inputNote.getText().toString().trim().isEmpty();
        }
        btnSave.setEnabled(ready);
        btnSave.setAlpha(ready ? 1f : 0.4f);
    }

    private void save() {
        dictation.cancel();
        Bundle args = requireArguments();
        Note note = new Note();
        note.docKey = args.getString(ARG_DOC_KEY, "");
        note.docTitle = args.getString(ARG_DOC_TITLE);
        note.type = type;
        note.startOffset = args.getInt(ARG_START);
        note.endOffset = args.getInt(ARG_END);
        note.quote = args.getString(ARG_QUOTE);
        note.sentence = args.getString(ARG_SENTENCE);
        note.createdAt = System.currentTimeMillis();

        if (Note.TYPE_WORD.equals(type)) {
            note.title = inputWord.getText().toString().trim();
            note.body = inputMeaning.getText().toString().trim();
            note.addToPractice = switchPractice.isChecked();
        } else if (Note.TYPE_QUESTION.equals(type)) {
            note.title = inputQuestion.getText().toString().trim();
            note.body = inputAnswer.getText().toString().trim();
            note.addToPractice = switchPractice.isChecked();
        } else {
            note.title = "";
            note.body = inputNote.getText().toString().trim();
        }
        ((Host) requireActivity()).onNoteReady(note);
        dismiss();
    }

    // Removes quotes, commas and other punctuation around a selected word.
    private static String trimPunctuation(String text) {
        return text.replaceAll("^[\\p{Punct}\\s“”‘’]+|[\\p{Punct}\\s“”‘’]+$", "");
    }
}
