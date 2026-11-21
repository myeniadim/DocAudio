package com.msku.ceng.docaudio;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Button;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    private static final String[] SUPPORTED_MIME_TYPES = {"application/pdf", "text/plain"};

    private final ActivityResultLauncher<String[]> documentPicker =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::openDocument);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        Button btnOpenDocument = findViewById(R.id.openDocumentButton);
        btnOpenDocument.setOnClickListener(v -> documentPicker.launch(SUPPORTED_MIME_TYPES));

        Button btnReader = findViewById(R.id.reader_button);
        btnReader.setOnClickListener(v -> startActivity(new Intent(this, ReaderActivity.class)));
    }

    private void openDocument(Uri uri) {
        if (uri == null) {
            return;
        }
        Intent intent = new Intent(this, ReaderActivity.class);
        intent.setData(uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(intent);
    }
}
