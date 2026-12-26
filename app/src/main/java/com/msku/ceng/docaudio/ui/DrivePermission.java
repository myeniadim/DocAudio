package com.msku.ceng.docaudio.ui;

import android.app.Activity;
import android.content.Context;
import android.util.Log;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.fragment.app.Fragment;

import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.ApiException;
import com.msku.ceng.docaudio.data.BookSync;

import java.util.function.Consumer;

/** Asks for access to Google Drive on behalf of a fragment, with Google's own screen when that is needed. */
public final class DrivePermission {

    private final Fragment fragment;
    private final ActivityResultLauncher<IntentSenderRequest> screen;
    private Consumer<Boolean> next;

    /** Has to be created together with the fragment, as a field. */
    public DrivePermission(Fragment fragment) {
        this.fragment = fragment;
        screen = fragment.registerForActivityResult(
                new ActivityResultContracts.StartIntentSenderForResult(), this::onAnswer);
    }

    /** @param next runs in any case, and is told whether there is access now */
    public void ask(Consumer<Boolean> next) {
        this.next = next;
        BookSync.authorize(fragment.requireContext()).addOnCompleteListener(task -> {
            if (!fragment.isAdded()) return;
            if (!task.isSuccessful()) {
                Log.w("DrivePermission", "Could not ask", task.getException());
                goOn(false);
            } else if (task.getResult().hasResolution() && task.getResult().getPendingIntent() != null) {
                screen.launch(new IntentSenderRequest.Builder(
                        task.getResult().getPendingIntent().getIntentSender()).build());
            } else {
                answered(true);
            }
        });
    }

    private void onAnswer(ActivityResult answer) {
        boolean granted = false;
        if (answer.getResultCode() == Activity.RESULT_OK) {
            try {
                AuthorizationResult result = Identity.getAuthorizationClient(fragment.requireContext())
                        .getAuthorizationResultFromIntent(answer.getData());
                granted = result.getAccessToken() != null;
            } catch (ApiException e) {
                Log.w("DrivePermission", "No access to Drive", e);
            }
        }
        answered(granted);
    }

    private void answered(boolean granted) {
        Context context = fragment.requireContext();
        BookSync.setAsked(context);
        if (granted) BookSync.sync(context);
        goOn(granted);
    }

    private void goOn(boolean granted) {
        // Null when the system has ended the app behind Google's screen.
        if (next != null) next.accept(granted);
        next = null;
    }
}
