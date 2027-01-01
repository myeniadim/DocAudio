package com.msku.ceng.docaudio.fragments;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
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
import com.msku.ceng.docaudio.ui.Messages;
import com.msku.ceng.docaudio.util.Languages;
import com.msku.ceng.docaudio.util.ReadingSpeed;
import com.msku.ceng.docaudio.util.ReadingVoice;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Bottom sheet with the phone's voices for one language. Each can be tried before choosing it. The choice is
 * saved with "Use this voice" and announced with the fragment result {@link #REQUEST}.
 */
public class VoiceSheet extends BottomSheetDialogFragment {

    public static final String REQUEST = "voice";

    private static final String ARG_LANGUAGE = "language";
    private static final String ARG_SAMPLE = "sample";
    private static final String STATE_SELECTED = "selected";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final VoiceAdapter adapter = new VoiceAdapter();

    private Locale language;
    private List<Voice> voices = Collections.emptyList();
    private String selected = ReadingVoice.DEFAULT;
    // The voice being tried, or null.
    private String sampling;
    private int sampleCount = 0;

    private TextToSpeech tts;
    private boolean connected = false;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;

    /** The sample is a piece of the document, so it is in the right language. */
    public static VoiceSheet newInstance(Locale language, String sample) {
        Bundle args = new Bundle();
        args.putString(ARG_LANGUAGE, language.toLanguageTag());
        args.putString(ARG_SAMPLE, sample);
        VoiceSheet sheet = new VoiceSheet();
        sheet.setArguments(args);
        return sheet;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.sheet_voice, container, false);
        language = Locale.forLanguageTag(requireArguments().getString(ARG_LANGUAGE, ""));
        selected = savedInstanceState != null ? savedInstanceState.getString(STATE_SELECTED, ReadingVoice.DEFAULT)
                : ReadingVoice.get(requireContext(), language);
        ((TextView) view.findViewById(R.id.voiceHint)).setText(getString(R.string.voice_hint, Languages.name(language)));
        RecyclerView list = view.findViewById(R.id.voiceList);
        list.setLayoutManager(new LinearLayoutManager(requireContext()));
        list.setItemAnimator(null);
        list.setAdapter(adapter);
        view.findViewById(R.id.voiceClose).setOnClickListener(v -> dismiss());
        view.findViewById(R.id.voiceUse).setOnClickListener(v -> use());
        View install = view.findViewById(R.id.voiceInstall);
        install.setOnClickListener(v -> {
            try {
                startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));
                dismiss();
            } catch (ActivityNotFoundException e) {
                install.setVisibility(View.GONE);
            }
        });
        connectEngine();
        return view;
    }

    private void connectEngine() {
        AudioAttributes speech = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
        audioManager = requireContext().getSystemService(AudioManager.class);
        // Held from the first sample until the sheet closes: the reading pauses meanwhile and then goes on.
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(speech)
                .setOnAudioFocusChangeListener(change -> {
                    if (change < 0) stopSample();
                }, handler)
                .build();
        tts = new TextToSpeech(requireContext().getApplicationContext(), status -> handler.post(() -> onEngineReady(status)));
        tts.setAudioAttributes(speech);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String id) { }

            @Override
            public void onDone(String id) {
                handler.post(() -> onSampleEnded(id));
            }

            @Override
            public void onError(String id) {
                handler.post(() -> onSampleFailed(id));
            }
        });
    }

    private void onEngineReady(int status) {
        // The sheet may have been closed while the engine was starting.
        if (getView() == null) return;
        connected = status == TextToSpeech.SUCCESS && ReadingVoice.apply(tts, language, ReadingVoice.DEFAULT);
        if (!connected) {
            View view = requireView();
            ((TextView) view.findViewById(R.id.voiceHint)).setText(getString(R.string.voice_none, Languages.name(language)));
            view.findViewById(R.id.voiceList).setVisibility(View.GONE);
            view.findViewById(R.id.voiceUse).setEnabled(false);
            return;
        }
        voices = ReadingVoice.available(tts, language);
        // The chosen voice may have been removed from the phone.
        if (positionOf(selected) < 0) selected = ReadingVoice.DEFAULT;
        adapter.notifyDataSetChanged();
        ((RecyclerView) requireView().findViewById(R.id.voiceList)).scrollToPosition(positionOf(selected));
    }

    // The default voice comes first in the list.
    private String nameAt(int position) {
        return position == 0 ? ReadingVoice.DEFAULT : voices.get(position - 1).getName();
    }

    private int positionOf(String name) {
        for (int i = 0; i <= voices.size(); i++) {
            if (nameAt(i).equals(name)) return i;
        }
        return -1;
    }

    private void toggleSample(String name) {
        if (!connected) return;
        if (name.equals(sampling)) {
            stopSample();
            return;
        }
        if (audioManager.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        ReadingVoice.apply(tts, language, name);
        tts.setSpeechRate(ReadingSpeed.get(requireContext()) / 100f);
        sampling = name;
        String id = "SAMPLE_" + ++sampleCount;
        if (tts.speak(requireArguments().getString(ARG_SAMPLE, ""), TextToSpeech.QUEUE_FLUSH, null, id)
                != TextToSpeech.SUCCESS) {
            sampling = null;
        }
        adapter.notifyDataSetChanged();
    }

    private void stopSample() {
        if (sampling == null) return;
        sampling = null;
        tts.stop();
        adapter.notifyDataSetChanged();
    }

    private void onSampleEnded(String id) {
        // Another voice may already be speaking.
        if (!id.equals("SAMPLE_" + sampleCount)) return;
        sampling = null;
        adapter.notifyDataSetChanged();
    }

    private void onSampleFailed(String id) {
        if (sampling == null || !id.equals("SAMPLE_" + sampleCount)) return;
        if (ReadingVoice.isOnline(tts)) Messages.show(requireView(), R.string.voice_online_failed, null);
        onSampleEnded(id);
    }

    private void use() {
        if (!connected) return;
        if (!selected.equals(ReadingVoice.get(requireContext(), language))) {
            ReadingVoice.set(requireContext(), language, selected);
            getParentFragmentManager().setFragmentResult(REQUEST, Bundle.EMPTY);
        }
        dismiss();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_SELECTED, selected);
    }

    // Nobody can stop a sample once the app is out of sight.
    @Override
    public void onStop() {
        stopSample();
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        tts.shutdown();
        handler.removeCallbacksAndMessages(null);
        audioManager.abandonAudioFocusRequest(focusRequest);
        super.onDestroyView();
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
            BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
            // A long list leaves some of the reader in sight, except in landscape where there is no room for that.
            DisplayMetrics screen = getResources().getDisplayMetrics();
            if (screen.heightPixels > screen.widthPixels) behavior.setMaxHeight(Math.round(screen.heightPixels * 0.85f));
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        });
        return dialog;
    }

    private class VoiceAdapter extends RecyclerView.Adapter<VoiceHolder> {

        @NonNull
        @Override
        public VoiceHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VoiceHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_voice, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VoiceHolder holder, int position) {
            String name = nameAt(position);
            // Android does not tell what a voice is called or who it sounds like, only where it comes from.
            String title = position == 0 ? getString(R.string.voice_default) : getString(R.string.voice_number, position);
            holder.name.setText(title);
            holder.origin.setText(position == 0 ? getString(R.string.voice_default_hint) : origin(voices.get(position - 1)));

            boolean isSelected = name.equals(selected);
            holder.radio.setImageResource(isSelected ? R.drawable.ic_radio_on : R.drawable.ic_radio_off);
            holder.itemView.setBackgroundResource(isSelected ? R.drawable.bg_input_shadow : R.drawable.bg_choice);
            holder.itemView.setSelected(isSelected);
            holder.itemView.setOnClickListener(v -> {
                selected = name;
                notifyDataSetChanged();
            });

            boolean isSampling = name.equals(sampling);
            holder.sample.setImageResource(isSampling ? R.drawable.ic_pause : R.drawable.ic_play);
            holder.sample.setContentDescription(
                    getString(isSampling ? R.string.voice_sample_stop : R.string.voice_sample_play, title));
            holder.sample.setOnClickListener(v -> toggleSample(name));
        }

        private String origin(Voice voice) {
            String country = voice.getLocale().getDisplayCountry(Locale.ENGLISH);
            String origin = country.isEmpty() ? Languages.name(language)
                    : getString(R.string.voice_origin, Languages.name(language), country);
            return voice.isNetworkConnectionRequired() ? getString(R.string.voice_online, origin) : origin;
        }

        @Override
        public int getItemCount() {
            return voices.size() + 1;
        }
    }

    private static class VoiceHolder extends RecyclerView.ViewHolder {
        private final ImageView radio;
        private final TextView name, origin;
        private final ImageButton sample;

        VoiceHolder(@NonNull View itemView) {
            super(itemView);
            radio = itemView.findViewById(R.id.voiceRadio);
            name = itemView.findViewById(R.id.voiceName);
            origin = itemView.findViewById(R.id.voiceOrigin);
            sample = itemView.findViewById(R.id.voiceSample);
        }
    }
}
