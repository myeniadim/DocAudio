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
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;

/** Small helpers for documents picked by the user. */
public final class Documents {

    public static final String MIME_PDF = "application/pdf";
    public static final String MIME_EPUB = "application/epub+zip";
    public static final String MIME_TXT = "text/plain";
    /** Everything the app can read. */
    public static final String[] MIME_TYPES = {MIME_PDF, MIME_EPUB, MIME_TXT};

    /** Told about every page of a scanned PDF before its text is recognized. */
    public interface OcrProgress {
        void onPage(int page, int pageCount);
    }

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

    public static String mimeTypeOf(String kind) {
        if (Book.KIND_PDF.equals(kind)) return MIME_PDF;
        return Book.KIND_EPUB.equals(kind) ? MIME_EPUB : MIME_TXT;
    }

    /**
     * Reads the text of the document and its chapters. Slow, so not for the main thread. A PDF without any
     * text is a scan; its text is recognized, and interrupting the thread stops that.
     *
     * @param recognized where the recognized text of a scan is kept
     */
    public static DocumentText read(Context context, File file, String kind, File recognized,
                                    OcrProgress progress) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            if (Book.KIND_EPUB.equals(kind)) return Epub.read(in);
            if (Book.KIND_PDF.equals(kind)) {
                PDFBoxResourceLoader.init(context.getApplicationContext());
                try (PDDocument document = PDDocument.load(in)) {
                    DocumentText text = PdfText.read(document);
                    if (!text.text.isEmpty()) return text;
                    List<String> pages = Ocr.readPages(file, recognized, progress);
                    int[] pageStarts = new int[Math.max(pages.size(), document.getNumberOfPages()) + 1];
                    String raw = OcrText.joinPages(pages, pageStarts);
                    return PdfText.withChapters(document, raw, pageStarts);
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
    public static int pageCount(File file) {
        try (ParcelFileDescriptor opened = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) {
            try (PdfRenderer pdf = new PdfRenderer(opened)) {
                return pdf.getPageCount();
            }
        } catch (IOException | RuntimeException e) {
            return 0;
        }
    }
}
