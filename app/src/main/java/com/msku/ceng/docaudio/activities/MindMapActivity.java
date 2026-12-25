package com.msku.ceng.docaudio.activities;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.AppDatabase;
import com.msku.ceng.docaudio.data.Idea;
import com.msku.ceng.docaudio.fragments.IdeaSheet;
import com.msku.ceng.docaudio.ui.MindMapView;
import com.msku.ceng.docaudio.ui.NoteDialogs;
import com.msku.ceng.docaudio.util.MindMap;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The mind map of one book. Choosing to listen from an idea finishes the screen with
 * {@link NotesActivity#EXTRA_OFFSET} and {@link ReaderActivity#EXTRA_PLAY} on the result.
 */
public class MindMapActivity extends AppCompatActivity {

    private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor();
    private String docKey = "";
    private String docTitle = "";
    private MindMapView map;
    private View empty;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_mind_map);

        View root = findViewById(R.id.mapRoot);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        Intent intent = getIntent();
        if (intent.hasExtra(NotesActivity.EXTRA_DOC_KEY)) docKey = intent.getStringExtra(NotesActivity.EXTRA_DOC_KEY);
        if (intent.hasExtra(NotesActivity.EXTRA_DOC_TITLE)) docTitle = intent.getStringExtra(NotesActivity.EXTRA_DOC_TITLE);
        ((TextView) findViewById(R.id.mapTitle)).setText(docTitle);
        map = findViewById(R.id.mindMap);
        empty = findViewById(R.id.mapEmpty);

        findViewById(R.id.btnMapBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnAddIdea).setOnClickListener(v -> addIdea(Idea.BOOK));
        getSupportFragmentManager().setFragmentResultListener(IdeaSheet.REQUEST, this, (request, result) -> load());
        load();
    }

    private void load() {
        dbExecutor.execute(() -> {
            List<Idea> ideas = AppDatabase.get(this).ideaDao().forDocument(docKey);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                List<MindMap.Branch> branches = MindMap.branches(ideas);
                map.show(docTitle, branches, idea -> showActions(idea, branches));
                empty.setVisibility(branches.isEmpty() ? View.VISIBLE : View.GONE);
            });
        });
    }

    private void addIdea(long parentId) {
        Idea idea = new Idea();
        idea.docKey = docKey;
        idea.parentId = parentId;
        IdeaSheet.forIdea(idea).showOnce(getSupportFragmentManager());
    }

    private void showActions(Idea idea, List<MindMap.Branch> branches) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        dialog.setContentView(R.layout.sheet_idea_actions);
        dialog.getWindow().setDimAmount(0.32f);
        dialog.getBehavior().setSkipCollapsed(true);
        dialog.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        // The sheet gets its own background when it is shown, so ours comes after that.
        dialog.setOnShowListener(d -> dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet)
                .setBackgroundResource(R.drawable.bg_sheet));
        ((TextView) dialog.findViewById(R.id.ideaActionsText)).setText(idea.text);

        View listen = dialog.findViewById(R.id.actionListen);
        listen.setVisibility(idea.hasSentence() ? View.VISIBLE : View.GONE);
        listen.setOnClickListener(v -> {
            dialog.dismiss();
            listenFrom(idea);
        });
        dialog.findViewById(R.id.actionEdit).setOnClickListener(v -> {
            dialog.dismiss();
            IdeaSheet.forIdea(idea).showOnce(getSupportFragmentManager());
        });
        View addUnder = dialog.findViewById(R.id.actionAddUnder);
        addUnder.setVisibility(idea.parentId == Idea.BOOK ? View.VISIBLE : View.GONE);
        addUnder.setOnClickListener(v -> {
            dialog.dismiss();
            addIdea(idea.id);
        });
        dialog.findViewById(R.id.actionDelete).setOnClickListener(v -> {
            dialog.dismiss();
            int under = 0;
            for (MindMap.Branch branch : branches) {
                if (branch.idea.id == idea.id) under = branch.children.size();
            }
            NoteDialogs.confirmDeleteIdea(this, idea, under, () -> delete(idea));
        });
        dialog.show();
    }

    private void listenFrom(Idea idea) {
        setResult(RESULT_OK, new Intent()
                .putExtra(NotesActivity.EXTRA_OFFSET, idea.startOffset)
                .putExtra(ReaderActivity.EXTRA_PLAY, true));
        finish();
    }

    private void delete(Idea idea) {
        dbExecutor.execute(() -> AppDatabase.get(this).ideaDao().deleteWithChildren(idea.id));
        load();
    }

    @Override
    protected void onDestroy() {
        dbExecutor.shutdown();
        super.onDestroy();
    }
}
