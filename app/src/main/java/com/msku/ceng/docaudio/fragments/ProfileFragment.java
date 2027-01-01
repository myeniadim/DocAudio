package com.msku.ceng.docaudio.fragments;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.exceptions.ClearCredentialException;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;

import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.activities.SignInActivity;
import com.msku.ceng.docaudio.data.BookSync;
import com.msku.ceng.docaudio.data.Note;
import com.msku.ceng.docaudio.data.Store;
import com.msku.ceng.docaudio.playback.ReadingService;
import com.msku.ceng.docaudio.ui.NoteDialogs;
import com.msku.ceng.docaudio.util.Languages;
import com.msku.ceng.docaudio.util.ReadingSpeed;
import com.msku.ceng.docaudio.util.ReadingVoice;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The Profile tab, with the user's account. The numbers come from the real data. The settings are the
 * same ones the reader uses, for every book.
 */
public class ProfileFragment extends Fragment {

    /** How long changes get to reach the cloud before the screen says they are not saved. */
    private static final long SAVING_MS = 2500;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** Something was changed on another phone, or has just come in from the cloud. */
    private final Runnable reload = this::load;
    private TextView saveState, btnSignOut;
    private TextView voiceValue, speedValue;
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

        showAccount(view);
        saveState = view.findViewById(R.id.profileSaveState);
        btnSignOut = view.findViewById(R.id.btnSignOut);
        btnSignOut.setOnClickListener(v -> signOut());

        voiceValue = view.findViewById(R.id.voiceSettingValue);
        view.findViewById(R.id.voiceSettingRow).setOnClickListener(v ->
                show(LanguageSheet.forVoice(requireContext()), "voice_language"));
        getChildFragmentManager().setFragmentResultListener(LanguageSheet.REQUEST_VOICE, getViewLifecycleOwner(),
                (request, result) -> {
                    Locale language = Locale.forLanguageTag(result.getString(LanguageSheet.RESULT_LANGUAGE, ""));
                    show(VoiceSheet.newInstance(language, ReadingVoice.sample(language)), "voice");
                });
        getChildFragmentManager().setFragmentResultListener(VoiceSheet.REQUEST, getViewLifecycleOwner(),
                (request, result) -> {
                    showVoice();
                    ReadingService.voiceChanged();
                });

        speedValue = view.findViewById(R.id.speedSettingValue);
        view.findViewById(R.id.speedSettingRow).setOnClickListener(v -> show(new SpeedSheet(), "speed"));
        getChildFragmentManager().setFragmentResultListener(SpeedSheet.REQUEST, getViewLifecycleOwner(),
                (request, result) -> {
                    showSpeed();
                    ReadingService.speedChanged();
                });

        TextView languageValue = view.findViewById(R.id.spokenLanguagesValue);
        showSpokenLanguages(languageValue);
        view.findViewById(R.id.spokenLanguagesRow).setOnClickListener(v ->
                LanguageSheet.forSpeaking(requireContext()).show(getChildFragmentManager(), "language"));
        getChildFragmentManager().setFragmentResultListener(LanguageSheet.REQUEST, getViewLifecycleOwner(),
                (request, result) -> showSpokenLanguages(languageValue));
        return view;
    }

    // A quick second tap must not open the sheet twice.
    private void show(DialogFragment sheet, String tag) {
        if (getChildFragmentManager().findFragmentByTag(tag) == null) sheet.show(getChildFragmentManager(), tag);
    }

    private void showVoice() {
        List<String> names = new ArrayList<>();
        for (Locale language : ReadingVoice.chosen(requireContext(), Languages.mine(requireContext()))) {
            names.add(Languages.name(language));
        }
        voiceValue.setText(names.isEmpty() ? getString(R.string.voice_default)
                : getString(R.string.setting_voice_chosen, TextUtils.join(", ", names)));
    }

    private void showSpeed() {
        speedValue.setText(ReadingSpeed.label(ReadingSpeed.get(requireContext())));
    }

    private void showSpokenLanguages(TextView target) {
        List<String> names = new ArrayList<>();
        for (Locale language : Languages.spoken(requireContext())) names.add(Languages.name(language));
        target.setText(TextUtils.join(", ", names));
    }

    @Override
    public void onResume() {
        super.onResume();
        // The reader can change these too.
        showVoice();
        showSpeed();
        Store.observe(reload);
        load();
    }

    @Override
    public void onPause() {
        Store.stopObserving(reload);
        super.onPause();
    }

    private void showAccount(View view) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        String email = user.getEmail() == null ? "" : user.getEmail();
        String name = TextUtils.isEmpty(user.getDisplayName()) ? email : user.getDisplayName();
        ((TextView) view.findViewById(R.id.profileName)).setText(name);
        ((TextView) view.findViewById(R.id.profileEmail)).setText(email);
        ((TextView) view.findViewById(R.id.profileInitial))
                .setText(name.isEmpty() ? "" : name.substring(0, 1).toUpperCase(Locale.getDefault()));
    }

    // Says whether every change is in the user's account. Nothing is said while that is being found out.
    private void showSaveState() {
        Task<Void> saved = Store.get(requireContext()).whenSaved();
        saved.addOnSuccessListener(done -> showSaved(true));
        saveState.postDelayed(() -> {
            if (!saved.isComplete()) showSaved(false);
        }, SAVING_MS);
    }

    private void showSaved(boolean saved) {
        if (getView() == null) return;
        saveState.setText(saved ? R.string.profile_saved : R.string.profile_not_saved);
        saveState.setTextColor(ContextCompat.getColor(requireContext(),
                saved ? R.color.note_text : R.color.status_error));
    }

    // Changes that are still on their way get a moment. If they cannot leave the phone, the user decides.
    private void signOut() {
        btnSignOut.setEnabled(false);
        btnSignOut.setText(R.string.signing_out);
        ReadingService.closeAny();
        Task<Void> saved = Store.get(requireContext()).whenSaved();
        final View view = requireView();
        final boolean[] answered = {false};
        saved.addOnSuccessListener(done -> {
            if (answered[0] || getView() != view) return;
            answered[0] = true;
            leaveIfBooksAreSafe();
        });
        view.postDelayed(() -> {
            if (answered[0] || getView() != view) return;
            answered[0] = true;
            btnSignOut.setEnabled(true);
            btnSignOut.setText(R.string.sign_out);
            showSaved(false);
            NoteDialogs.confirmSignOut(requireContext(), R.string.sign_out_message, this::leave);
        }, SAVING_MS);
    }

    // Signing out removes the files from the phone, so the user should know which ones are nowhere else.
    private void leaveIfBooksAreSafe() {
        final Context app = requireContext().getApplicationContext();
        executor.execute(() -> {
            boolean safe = BookSync.onlyHere(app).isEmpty();
            if (getActivity() == null) return;
            requireActivity().runOnUiThread(() -> {
                if (getView() == null) return;
                if (safe) {
                    leave();
                    return;
                }
                btnSignOut.setEnabled(true);
                btnSignOut.setText(R.string.sign_out);
                NoteDialogs.confirmSignOut(requireContext(), R.string.sign_out_books_message, this::leave);
            });
        });
    }

    private void leave() {
        if (getActivity() == null) return;
        final Activity activity = requireActivity();
        final Context app = activity.getApplicationContext();
        Store.stopObserving(reload);
        btnSignOut.setEnabled(false);
        // Google then asks for the account again instead of using the last one.
        CredentialManager.create(app).clearCredentialStateAsync(new ClearCredentialStateRequest(),
                new CancellationSignal(), Runnable::run,
                new CredentialManagerCallback<Void, ClearCredentialException>() {
                    @Override
                    public void onResult(Void result) { }

                    @Override
                    public void onError(@NonNull ClearCredentialException e) { }
                });
        Store.signOut().addOnCompleteListener(done -> {
            BookSync.reset(app);
            activity.startActivity(new Intent(activity, SignInActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        });
    }

    private void load() {
        showSaveState();
        final Context app = requireContext().getApplicationContext();
        executor.execute(() -> {
            int books = Store.get(app).books().size();
            List<Note> notes = Store.get(app).notesWithText();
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
