package com.msku.ceng.docaudio.fragments;

import android.Manifest;
import android.app.Dialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.AppDatabase;
import com.msku.ceng.docaudio.data.Idea;
import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.ui.Dictation;
import com.msku.ceng.docaudio.ui.MindMapView;
import com.msku.ceng.docaudio.util.Languages;
import com.msku.ceng.docaudio.util.MindMap;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Bottom sheet that adds an idea to a book's mind map or changes one. It saves the idea itself and then
 * sends the fragment result {@link #REQUEST}.
 */
public class IdeaSheet extends BottomSheetDialogFragment {

    public static final String REQUEST = "idea";
    private static final String TAG = "idea";

    private static final String ARG_ID = "id";
    private static final String ARG_DOC_KEY = "docKey";
    private static final String ARG_TEXT = "text";
    private static final String ARG_PARENT = "parent";
    private static final String ARG_START = "start";
    private static final String ARG_QUOTE = "quote";
    private static final String STATE_PARENT = "parent";

    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private long parentId;
    private EditText input;
    private TextView counter;
    private View btnSave;
    private ViewGroup connectList;
    private Dictation dictation;
    private Dictation.Field dictationField;
    private final ActivityResultLauncher<String> askForMic = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), this::onMicAnswer);

    /** For a new idea, or for an existing one when it has an id. */
    public static IdeaSheet forIdea(Idea idea) {
        Bundle args = new Bundle();
        args.putLong(ARG_ID, idea.id);
        args.putString(ARG_DOC_KEY, idea.docKey);
        args.putString(ARG_TEXT, idea.text);
        args.putLong(ARG_PARENT, idea.parentId);
        args.putInt(ARG_START, idea.startOffset);
        args.putString(ARG_QUOTE, idea.quote);
        IdeaSheet sheet = new IdeaSheet();
        sheet.setArguments(args);
        return sheet;
    }

    /** Starts a new idea from a note, with the note's text and its place in the book. */
    public static IdeaSheet forNote(Note note) {
        Idea idea = new Idea();
        idea.docKey = note.docKey;
        idea.text = MindMap.textOf(note);
        idea.startOffset = note.startOffset;
        idea.quote = note.sentence;
        return forIdea(idea);
    }

    /** Shows the sheet, unless one is open already. */
    public void showOnce(FragmentManager manager) {
        if (manager.findFragmentByTag(TAG) == null) show(manager, TAG);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.sheet_idea, container, false);
        Bundle args = requireArguments();
        parentId = (savedInstanceState == null ? args : savedInstanceState)
                .getLong(savedInstanceState == null ? ARG_PARENT : STATE_PARENT);

        ((TextView) view.findViewById(R.id.ideaTitle)).setText(isNew() ? R.string.idea_new : R.string.idea_edit);
        String quote = args.getString(ARG_QUOTE);
        view.findViewById(R.id.ideaQuoteRow).setVisibility(quote == null ? View.GONE : View.VISIBLE);
        ((TextView) view.findViewById(R.id.ideaQuote)).setText("“" + quote + "”");

        input = view.findViewById(R.id.inputIdea);
        counter = view.findViewById(R.id.ideaCounter);
        btnSave = view.findViewById(R.id.ideaSave);
        connectList = view.findViewById(R.id.connectList);
        input.setText(args.getString(ARG_TEXT));
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                showLength();
            }
        });
        showLength();

        ((TextView) btnSave).setText(isNew() ? R.string.idea_add : R.string.idea_save);
        btnSave.setOnClickListener(v -> save());
        view.findViewById(R.id.ideaCancel).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.ideaClose).setOnClickListener(v -> dismiss());
        setUpDictation(view);
        loadConnections(view.findViewById(R.id.connectGroup));
        return view;
    }

    private boolean isNew() {
        return requireArguments().getLong(ARG_ID) == 0;
    }

    private void showLength() {
        int length = MindMap.oneLine(input.getText().toString()).length();
        boolean tooLong = length > MindMap.MAX_LENGTH;
        counter.setText(getString(R.string.idea_length, length, MindMap.MAX_LENGTH));
        counter.setTextColor(ContextCompat.getColor(requireContext(),
                tooLong ? R.color.status_error : R.color.text_secondary));
        boolean ready = length > 0 && !tooLong;
        btnSave.setEnabled(ready);
        btnSave.setAlpha(ready ? 1f : 0.4f);
    }

    // An idea goes under the book or under a main idea.
    private void loadConnections(View group) {
        final Context app = requireContext().getApplicationContext();
        final String docKey = requireArguments().getString(ARG_DOC_KEY, "");
        final long id = requireArguments().getLong(ARG_ID);
        dbExecutor.execute(() -> {
            List<MindMap.Branch> branches = MindMap.branches(AppDatabase.get(app).ideaDao().forDocument(docKey));
            if (getActivity() == null) return;
            requireActivity().runOnUiThread(() -> {
                if (getView() == null) return;
                for (MindMap.Branch branch : branches) {
                    // An idea that has others under it stays a main idea.
                    if (branch.idea.id == id && !branch.children.isEmpty()) group.setVisibility(View.GONE);
                }
                showConnections(branches, id);
            });
        });
    }

    private void showConnections(List<MindMap.Branch> branches, long editedId) {
        connectList.removeAllViews();
        addConnection(getString(R.string.idea_whole_book), Idea.BOOK, -1, branches, editedId);
        for (int i = 0; i < branches.size(); i++) {
            Idea idea = branches.get(i).idea;
            if (idea.id != editedId) addConnection(idea.text, idea.id, i, branches, editedId);
        }
    }

    private void addConnection(String label, long id, int branch, List<MindMap.Branch> branches, long editedId) {
        TextView chip = (TextView) getLayoutInflater().inflate(R.layout.item_connection, connectList, false);
        chip.setText(label);
        boolean selected = id == parentId;
        chip.setSelected(selected);
        if (!selected) {
            chip.setBackgroundResource(R.drawable.bg_filter_unselected);
        } else if (branch < 0) {
            chip.setBackgroundResource(R.drawable.bg_primary_button);
        } else {
            chip.setBackground(MindMapView.box(requireContext(), branch));
        }
        chip.setOnClickListener(v -> {
            parentId = id;
            showConnections(branches, editedId);
        });
        connectList.addView(chip);
    }

    private void setUpDictation(View view) {
        ImageButton mic = view.findViewById(R.id.micIdea);
        dictation = new Dictation(requireContext(), Languages.forNotes(requireContext()), new Dictation.Listener() {
            @Override
            public void onListeningChanged(boolean listening) { }

            @Override
            public void onPermissionMissing() {
                dictation.showMicOff(true);
            }
        });
        dictationField = new Dictation.Field(input, mic, view.findViewById(R.id.statusIdea));
        dictation.addField(dictationField);
        mic.setOnClickListener(v -> {
            if (dictation.isListening(dictationField)) {
                dictation.stop();
            } else if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED) {
                dictation.start(dictationField);
            } else {
                askForMic.launch(Manifest.permission.RECORD_AUDIO);
            }
        });
    }

    private void onMicAnswer(boolean granted) {
        if (granted) {
            dictation.start(dictationField);
        } else {
            dictation.showMicOff(true);
        }
    }

    private void save() {
        dictation.cancel();
        btnSave.setEnabled(false);
        Bundle args = requireArguments();
        Idea idea = new Idea();
        idea.id = args.getLong(ARG_ID);
        idea.docKey = args.getString(ARG_DOC_KEY, "");
        idea.text = MindMap.oneLine(input.getText().toString());
        idea.parentId = parentId;
        idea.startOffset = args.getInt(ARG_START);
        idea.quote = args.getString(ARG_QUOTE);
        final Context app = requireContext().getApplicationContext();
        dbExecutor.execute(() -> {
            if (idea.id == 0) {
                AppDatabase.get(app).ideaDao().insert(idea);
            } else {
                AppDatabase.get(app).ideaDao().update(idea.id, idea.text, idea.parentId);
            }
            if (getActivity() == null) return;
            requireActivity().runOnUiThread(() -> {
                if (!isAdded()) return;
                getParentFragmentManager().setFragmentResult(REQUEST, new Bundle());
                dismissAllowingStateLoss();
            });
        });
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLong(STATE_PARENT, parentId);
    }

    @Override
    public void onStop() {
        dictation.cancel();
        super.onStop();
    }

    @Override
    public void onDestroy() {
        dbExecutor.shutdown();
        super.onDestroy();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = (BottomSheetDialog) super.onCreateDialog(savedInstanceState);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.getWindow().setDimAmount(0.32f);
        BottomSheetBehavior<?> behavior = dialog.getBehavior();
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.setOnShowListener(d -> {
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) sheet.setBackgroundResource(R.drawable.bg_sheet);
        });
        return dialog;
    }
}
