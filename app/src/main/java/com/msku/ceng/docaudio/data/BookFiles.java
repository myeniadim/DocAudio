package com.msku.ceng.docaudio.data;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.util.Documents;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * The files of the books, copied into the app. A file is named after its content, and that name is the docKey
 * of the book: the same file is the same book on every phone.
 */
public final class BookFiles {

    private static final String[] KINDS = {Book.KIND_PDF, Book.KIND_EPUB, Book.KIND_TXT};

    /** A file that was meant to be a book turned out to have other content. */
    static final class OtherFileException extends IOException { }

    interface Progress {
        void onBytes(long bytes);
    }

    private BookFiles() { }

    /** Copies a file the user has picked and describes it as a book. Not for the main thread. */
    @WorkerThread
    public static Book add(Context context, Uri uri) throws IOException {
        Book book = new Book();
        book.kind = Documents.kindOf(context, uri);
        book.title = Documents.displayName(context, uri, context.getString(R.string.library_untitled));
        book.addedAt = System.currentTimeMillis();
        book.lastOpenedAt = book.addedAt;

        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("Cannot open " + uri);
            book.docKey = keep(context, null, book.kind, in, bytes -> { });
        }
        return book;
    }

    /** Keeps the downloaded file of a book. */
    @WorkerThread
    static void save(Context context, String docKey, String kind, InputStream in, Progress progress)
            throws IOException {
        keep(context, docKey, kind, in, progress);
    }

    // Returns the docKey. The file only gets its name once it is complete.
    private static String keep(Context context, @Nullable String expected, String kind, InputStream in,
                               Progress progress) throws IOException {
        File folder = folder(context);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No folder for the books");
        File copy = File.createTempFile("adding", null, folder);
        try {
            String docKey = copy(in, copy, progress);
            if (expected != null && !expected.equals(docKey)) throw new OtherFileException();
            if (!copy.renameTo(new File(folder, nameOf(docKey, kind)))) throw new IOException("Could not keep it");
            return docKey;
        } finally {
            // Only still there when something went wrong.
            copy.delete();
        }
    }

    /** The file of a book, or null when it is not on this phone. */
    @Nullable
    public static File find(Context context, String docKey) {
        for (String kind : KINDS) {
            File file = new File(folder(context), nameOf(docKey, kind));
            if (file.isFile()) return file;
        }
        return null;
    }

    public static void delete(Context context, String docKey) {
        File file = find(context, docKey);
        if (file != null) file.delete();
        recognizedText(context, docKey).delete();
    }

    /** Where the text recognized in a scanned book is kept. */
    public static File recognizedText(Context context, String docKey) {
        return new File(folder(context), docKey + ".ocr");
    }

    public static void deleteAll(Context context) {
        File[] files = folder(context).listFiles();
        if (files == null) return;
        for (File file : files) file.delete();
    }

    private static File folder(Context context) {
        return new File(context.getFilesDir(), "books");
    }

    private static String nameOf(String docKey, String kind) {
        return docKey + "." + kind;
    }

    // Returns the SHA-256 of the content.
    private static String copy(InputStream in, File target, Progress progress) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
        try (OutputStream out = new FileOutputStream(target)) {
            DigestInputStream hashed = new DigestInputStream(in, digest);
            byte[] buffer = new byte[64 * 1024];
            int read;
            long bytes = 0;
            while ((read = hashed.read(buffer)) != -1) {
                out.write(buffer, 0, read);
                bytes += read;
                progress.onBytes(bytes);
            }
        }
        StringBuilder name = new StringBuilder();
        for (byte b : digest.digest()) name.append(String.format("%02x", b));
        return name.toString();
    }
}
