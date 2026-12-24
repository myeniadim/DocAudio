package com.msku.ceng.docaudio.util;

import android.content.Context;
import android.database.Cursor;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import com.msku.ceng.docaudio.data.Book;
import java.io.IOException;

/** Small helpers for documents picked by the user. */
public final class Documents {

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

    /** PDF or TXT, from the MIME type the provider reports. */
    public static String kindOf(Context context, Uri uri) {
        String mimeType = context.getContentResolver().getType(uri);
        return "application/pdf".equals(mimeType) ? Book.KIND_PDF : Book.KIND_TXT;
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
