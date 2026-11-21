package com.msku.ceng.docaudio;

import android.app.Dialog;
import android.os.Bundle;
import android.text.Editable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.graphics.Typeface;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.materialswitch.MaterialSwitch;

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

    private String type;
    private View tabText, tabWord, tabQuestion, groupText, groupWord, groupQuestion, practiceRow, quoteBar;
    private TextView sheetOverline;
    private EditText inputNote, inputWord, inputMeaning, inputQuestion, inputAnswer;
    private MaterialSwitch switchPractice;
    private View btnSave;

    /**
     * @param noteType   one of the Note.TYPE_* values (TEXT, WORD or QUESTION) to start with
     * @param sentence   the sentence the selection sits in
     * @param markStart  where the selection starts inside the sentence (or -1 when it spans sentences)
     */
    public static AddNoteSheet newInstance(String docKey, String docTitle, String noteType, int start, int end,
                                           String quote, String sentence, int sentenceNumber,
                                           int markStart, int markEnd) {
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

        selectType(args.getString(ARG_TYPE, Note.TYPE_TEXT));
        return view;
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
