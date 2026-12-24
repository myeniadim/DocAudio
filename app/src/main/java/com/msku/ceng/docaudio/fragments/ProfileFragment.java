package com.msku.ceng.docaudio.fragments;

import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.AppDatabase;
import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.ui.Messages;
import com.msku.ceng.docaudio.util.Languages;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Profile tab. The numbers come from the real data. The spoken languages can be chosen; the other settings
 * are shown as in the design but are not built yet, and tapping one says so.
 */
public class ProfileFragment extends Fragment {

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private TextView statBooks, statNotes, statWords;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_profile, container, false);
        statBooks = view.findViewById(R.id.statBooks);
        statNotes = view.findViewById(R.id.statNotes);
        statWords = view.findViewById(R.id.statWords);
        showStats(0, 0, 0);

        ViewGroup settings = view.findViewById(R.id.settingsCard);
        for (int i = 0; i < settings.getChildCount(); i++) {
            View row = settings.getChildAt(i);
            if ("setting".equals(row.getTag())) {
                row.setOnClickListener(v ->
                        Messages.show(view, R.string.settings_soon, requireActivity().findViewById(R.id.bottomNav)));
            }
        }

        TextView languageValue = view.findViewById(R.id.spokenLanguagesValue);
        showSpokenLanguages(languageValue);
        view.findViewById(R.id.spokenLanguagesRow).setOnClickListener(v ->
                LanguageSheet.forSpeaking(requireContext()).show(getChildFragmentManager(), "language"));
        getChildFragmentManager().setFragmentResultListener(LanguageSheet.REQUEST, getViewLifecycleOwner(),
                (request, result) -> showSpokenLanguages(languageValue));
        return view;
    }

    private void showSpokenLanguages(TextView target) {
        List<String> names = new ArrayList<>();
        for (Locale language : Languages.spoken(requireContext())) names.add(Languages.name(language));
        target.setText(TextUtils.join(", ", names));
    }

    @Override
    public void onResume() {
        super.onResume();
        final Context app = requireContext().getApplicationContext();
        executor.execute(() -> {
            int books = AppDatabase.get(app).bookDao().all().size();
            List<Note> notes = AppDatabase.get(app).noteDao().allWithText();
            int words = 0;
            for (Note note : notes) {
                if (Note.TYPE_WORD.equals(note.type)) words++;
            }
            final int b = books;
            final int n = notes.size();
            final int w = words;
            if (getActivity() != null) {
                requireActivity().runOnUiThread(() -> {
                    if (isAdded()) showStats(b, n, w);
                });
            }
        });
    }

    @Override
    public void onDestroy() {
        executor.shutdown();
        super.onDestroy();
    }

    private void showStats(int books, int notes, int words) {
        statBooks.setText(String.valueOf(books));
        statNotes.setText(String.valueOf(notes));
        statWords.setText(String.valueOf(words));
    }
}
