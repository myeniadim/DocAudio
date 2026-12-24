package com.msku.ceng.docaudio.fragments;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.util.Languages;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Bottom sheet with the user's few languages; "Add language" shows the rest. Tapping a language closes the sheet and delivers its language tag as the
 * fragment result {@link #REQUEST}, under {@link #RESULT_LANGUAGE}.
 */
public class LanguageSheet extends BottomSheetDialogFragment {

    public static final String REQUEST = "language";
    public static final String RESULT_LANGUAGE = "language";

    private static final String ARG_READING = "reading";
    private static final String ARG_MINE = "mine";
    private static final String ARG_OTHERS = "others";
    private static final String ARG_SELECTED = "selected";
    private static final String STATE_ADDING = "adding";

    private boolean adding = false;

    /** For the main language, in which the notes are kept. */
    public static LanguageSheet forNotes(Context context, Locale selected) {
        return newInstance(context, false, Languages.all(), selected);
    }

    /** For the reading language of a document. */
    public static LanguageSheet forReading(Context context, List<Locale> voices, Locale selected) {
        return newInstance(context, true, voices, selected);
    }

    private static LanguageSheet newInstance(Context context, boolean reading, List<Locale> available, Locale selected) {
        List<Locale> sorted = new ArrayList<>(available);
        sorted.remove(selected);
        sorted.sort((a, b) -> Languages.name(a).compareTo(Languages.name(b)));
        sorted.add(0, selected);
        Set<Locale> shortList = Languages.mine(context);
        ArrayList<String> mine = new ArrayList<>();
        ArrayList<String> others = new ArrayList<>();
        for (Locale language : sorted) {
            boolean isMine = language.equals(selected) || shortList.contains(language);
            (isMine ? mine : others).add(language.toLanguageTag());
        }

        Bundle args = new Bundle();
        args.putBoolean(ARG_READING, reading);
        args.putStringArrayList(ARG_MINE, mine);
        args.putStringArrayList(ARG_OTHERS, others);
        args.putString(ARG_SELECTED, selected.toLanguageTag());
        LanguageSheet sheet = new LanguageSheet();
        sheet.setArguments(args);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.sheet_language, container, false);
        boolean reading = requireArguments().getBoolean(ARG_READING);
        ((TextView) view.findViewById(R.id.languageHint)).setText(
                reading ? R.string.language_reading_hint : R.string.language_main_hint);
        view.findViewById(R.id.languageClose).setOnClickListener(v -> dismiss());

        View install = view.findViewById(R.id.languageInstall);
        install.setVisibility(reading ? View.VISIBLE : View.GONE);
        install.setOnClickListener(v -> {
            try {
                startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));
                dismiss();
            } catch (ActivityNotFoundException e) {
                install.setVisibility(View.GONE);
            }
        });

        RecyclerView list = view.findViewById(R.id.languageList);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        view.findViewById(R.id.languageAdd).setOnClickListener(v -> {
            adding = true;
            showLanguages(view);
            fitHeight();
        });
        adding = savedInstanceState != null && savedInstanceState.getBoolean(STATE_ADDING);
        showLanguages(view);
        return view;
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean(STATE_ADDING, adding);
    }

    // Shows the user's languages, or all the others while adding one.
    private void showLanguages(View view) {
        Bundle args = requireArguments();
        ((TextView) view.findViewById(R.id.languageTitle)).setText(adding ? R.string.language_add_title
                : args.getBoolean(ARG_READING) ? R.string.language_reading_title : R.string.language_main_title);
        List<String> others = args.getStringArrayList(ARG_OTHERS);
        view.findViewById(R.id.languageAdd).setVisibility(adding || others.isEmpty() ? View.GONE : View.VISIBLE);
        ((RecyclerView) view.findViewById(R.id.languageList)).setAdapter(new LanguageAdapter(
                adding ? others : args.getStringArrayList(ARG_MINE), args.getString(ARG_SELECTED)));
    }

    // The short list is as high as it needs to be; the long one gets a fixed height and scrolls.
    private void fitHeight() {
        View sheet = requireDialog().findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        sheet.getLayoutParams().height = adding
                ? Math.round(getResources().getDisplayMetrics().heightPixels * 0.75f)
                : ViewGroup.LayoutParams.WRAP_CONTENT;
        sheet.requestLayout();
    }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle savedInstanceState) {
        BottomSheetDialog dialog = (BottomSheetDialog) super.onCreateDialog(savedInstanceState);
        dialog.getWindow().setDimAmount(0.32f);
        dialog.setOnShowListener(d -> {
            View sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet == null) return;
            sheet.setBackgroundResource(R.drawable.bg_sheet);
            fitHeight();
            BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        });
        return dialog;
    }

    private void choose(String tag) {
        Languages.add(requireContext(), Locale.forLanguageTag(tag));
        Bundle result = new Bundle();
        result.putString(RESULT_LANGUAGE, tag);
        getParentFragmentManager().setFragmentResult(REQUEST, result);
        dismiss();
    }

    private class LanguageAdapter extends RecyclerView.Adapter<LanguageHolder> {
        private final List<String> tags;
        private final String selected;

        LanguageAdapter(List<String> tags, String selected) {
            this.tags = tags;
            this.selected = selected;
        }

        @NonNull
        @Override
        public LanguageHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new LanguageHolder(LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_language, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull LanguageHolder holder, int position) {
            String tag = tags.get(position);
            Locale language = Locale.forLanguageTag(tag);
            boolean isSelected = tag.equals(selected);
            holder.name.setText(Languages.name(language));
            holder.ownName.setText(Languages.ownName(language));
            holder.radio.setImageResource(isSelected ? R.drawable.ic_radio_on : R.drawable.ic_radio_off);
            holder.itemView.setBackgroundResource(isSelected ? R.drawable.bg_input_shadow : R.drawable.bg_choice);
            holder.itemView.setSelected(isSelected);
            holder.itemView.setOnClickListener(v -> choose(tag));
        }

        @Override
        public int getItemCount() {
            return tags.size();
        }
    }

    private static class LanguageHolder extends RecyclerView.ViewHolder {
        private final ImageView radio;
        private final TextView name, ownName;

        LanguageHolder(@NonNull View itemView) {
            super(itemView);
            radio = itemView.findViewById(R.id.languageRadio);
            name = itemView.findViewById(R.id.languageName);
            ownName = itemView.findViewById(R.id.languageOwnName);
        }
    }
}
