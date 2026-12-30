package com.msku.ceng.docaudio.util;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;

/** Recognizes the text of a scanned PDF on the phone. Only the Latin alphabet. */
final class Ocr {

    // About 200 dpi for an A4 page.
    private static final int LONG_SIDE = 2300;
    // Ends every page in the saved text.
    private static final char PAGE_END = '\f';

    private Ocr() { }

    /**
     * Every page is saved as soon as it is done, so a book is only recognized once and goes on where it
     * stopped. One at a time: a reader that is opened again waits until the one before has stopped.
     */
    static synchronized List<String> readPages(File pdf, File saved, Documents.OcrProgress progress)
            throws IOException {
        List<String> pages = load(saved);
        TextRecognizer recognizer = null;
        try (ParcelFileDescriptor opened = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY);
             PdfRenderer renderer = new PdfRenderer(opened)) {
            int count = renderer.getPageCount();
            if (pages.size() >= count) return pages;
            recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
            try (OutputStream out = new FileOutputStream(saved, true)) {
                while (pages.size() < count) {
                    if (Thread.interrupted()) throw new InterruptedIOException();
                    progress.onPage(pages.size() + 1, count);
                    String page = recognize(recognizer, renderer, pages.size());
                    out.write((page + PAGE_END).getBytes(StandardCharsets.UTF_8));
                    pages.add(page);
                }
            }
            return pages;
        } finally {
            if (recognizer != null) recognizer.close();
        }
    }

    private static List<String> load(File saved) throws IOException {
        List<String> pages = new ArrayList<>();
        if (!saved.isFile()) return pages;
        String text = new String(Files.readAllBytes(saved.toPath()), StandardCharsets.UTF_8);
        int start = 0;
        for (int end; (end = text.indexOf(PAGE_END, start)) >= 0; start = end + 1) {
            pages.add(text.substring(start, end));
        }
        if (start < text.length()) {
            // The app was ended while it saved a page. Drop that piece.
            Files.write(saved.toPath(), text.substring(0, start).getBytes(StandardCharsets.UTF_8));
        }
        return pages;
    }

    private static String recognize(TextRecognizer recognizer, PdfRenderer renderer, int index) throws IOException {
        Bitmap bitmap;
        try (PdfRenderer.Page page = renderer.openPage(index)) {
            float scale = LONG_SIDE / (float) Math.max(page.getWidth(), page.getHeight());
            bitmap = Bitmap.createBitmap(Math.max(32, Math.round(page.getWidth() * scale)),
                    Math.max(32, Math.round(page.getHeight() * scale)), Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(Color.WHITE);
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
        }
        Text result = await(recognizer.process(InputImage.fromBitmap(bitmap, 0)));
        bitmap.recycle();

        StringBuilder text = new StringBuilder();
        for (Text.TextBlock block : result.getTextBlocks()) {
            boolean sameBlock = false;
            for (Text.Line line : block.getLines()) {
                OcrText.append(text, line.getText(), sameBlock);
                sameBlock = true;
            }
        }
        return text.toString();
    }

    // Closing the recognizer in the middle of a page can leave the next one waiting forever, so an
    // interrupted thread still finishes its page.
    private static Text await(Task<Text> task) throws IOException {
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    return Tasks.await(task);
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
        } catch (ExecutionException e) {
            throw new IOException(e);
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }
}
