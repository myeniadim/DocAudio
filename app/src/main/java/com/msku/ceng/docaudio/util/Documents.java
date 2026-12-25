package com.msku.ceng.docaudio.util;

import android.content.Context;
import android.database.Cursor;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import com.msku.ceng.docaudio.data.Book;
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/** Small helpers for documents picked by the user. */
public final class Documents {

    public static final String MIME_PDF = "application/pdf";
    public static final String MIME_EPUB = "application/epub+zip";
    public static final String MIME_TXT = "text/plain";

    private Documents() { }

    /** The file name without its extension, or the fallback when the provider has no name. */
    public static String displayName(Context context, Uri uri, String fallback) {
        try (Cursor cursor = context.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && !name.isEmpty()) {
                    int dot = name.lastIndexOf('.');
                    return dot > 0 ? name.substring(0, dot) : name;
                }
            }
        } catch (RuntimeException ignored) {
            // Fall back below.
        }
        return fallback;
    }

    /** PDF, EPUB or TXT, from the MIME type the provider reports. */
    public static String kindOf(Context context, Uri uri) {
        String mimeType = context.getContentResolver().getType(uri);
        if (MIME_PDF.equals(mimeType)) return Book.KIND_PDF;
        return MIME_EPUB.equals(mimeType) ? Book.KIND_EPUB : Book.KIND_TXT;
    }

    /** Reads the text of the document and its chapters. Slow, so not for the main thread. */
    public static DocumentText read(Context context, Uri uri) throws IOException {
        String kind = kindOf(context, uri);
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("Cannot open " + uri);
            if (Book.KIND_EPUB.equals(kind)) return Epub.read(in);
            if (Book.KIND_PDF.equals(kind)) {
                PDFBoxResourceLoader.init(context.getApplicationContext());
                try (PDDocument document = PDDocument.load(in)) {
                    return PdfText.read(document);
                }
            }
            StringBuilder text = new StringBuilder();
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            char[] buffer = new char[8192];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                text.append(buffer, 0, read);
            }
            return DocumentText.of(text.toString(), Collections.emptyList());
        }
    }

    /** How many pages the PDF has, or 0 when it cannot be opened. */
    public static int pageCount(Context context, Uri uri) {
        try (ParcelFileDescriptor file = context.getContentResolver().openFileDescriptor(uri, "r")) {
            if (file == null) return 0;
            try (PdfRenderer pdf = new PdfRenderer(file)) {
                return pdf.getPageCount();
            }
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }
}
