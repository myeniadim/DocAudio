package com.msku.ceng.docaudio.activities;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.util.Log;
import android.view.View;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.credentials.Credential;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;

import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption;
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.GoogleAuthProvider;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.Store;
import com.msku.ceng.docaudio.ui.Messages;

/** The first screen until the user signs in with a Google account. */
public class SignInActivity extends AppCompatActivity {

    private static final String TAG = "SignIn";

    private View button;
    private TextView label;
    private final CancellationSignal cancel = new CancellationSignal();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // The cream background is light, so the status and navigation bar icons must be dark.
        EdgeToEdge.enable(this,
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT));
        setContentView(R.layout.activity_sign_in);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.signInRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        button = findViewById(R.id.btnGoogle);
        label = findViewById(R.id.btnGoogleLabel);
        button.setOnClickListener(v -> chooseAccount());
    }

    private void chooseAccount() {
        showBusy(R.string.sign_in_busy);
        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(
                        new GetSignInWithGoogleOption.Builder(getString(R.string.default_web_client_id)).build())
                .build();
        CredentialManager.create(this).getCredentialAsync(this, request, cancel, ContextCompat.getMainExecutor(this),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse response) {
                        onAccountChosen(response.getCredential());
                    }

                    @Override
                    public void onError(@NonNull GetCredentialException e) {
                        // Closing Google's window is a choice, not a problem.
                        if (e instanceof GetCredentialCancellationException) {
                            showReady();
                            return;
                        }
                        fail(e, e instanceof NoCredentialException
                                ? R.string.sign_in_no_account : R.string.sign_in_failed);
                    }
                });
    }

    private void onAccountChosen(Credential credential) {
        if (!GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL.equals(credential.getType())) {
            fail(null, R.string.sign_in_failed);
            return;
        }
        String token = GoogleIdTokenCredential.createFrom(credential.getData()).getIdToken();
        FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(token, null))
                .addOnSuccessListener(this, result -> fetchLibrary())
                .addOnFailureListener(this, e -> fail(e, R.string.sign_in_failed));
    }

    // If this fails, the library still opens and fills up as soon as there is a connection.
    private void fetchLibrary() {
        showBusy(R.string.sign_in_fetching);
        Store.get(this).download().addOnCompleteListener(this, done -> {
            startActivity(new Intent(this, MainActivity.class));
            finish();
        });
    }

    private void showBusy(@StringRes int text) {
        button.setEnabled(false);
        label.setText(text);
    }

    private void showReady() {
        button.setEnabled(true);
        label.setText(R.string.sign_in_google);
    }

    private void fail(Exception cause, @StringRes int message) {
        Log.w(TAG, "Could not sign in", cause);
        showReady();
        Messages.show(findViewById(R.id.signInRoot), message, button);
    }

    @Override
    protected void onDestroy() {
        cancel.cancel();
        super.onDestroy();
    }
}
