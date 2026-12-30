package com.msku.ceng.docaudio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.msku.ceng.docaudio.data.Book;
import com.msku.ceng.docaudio.util.DocumentText;
import com.msku.ceng.docaudio.util.Documents;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class ScannedPdfTest {

    private Context context;
    private File pdf;
    private File recognized;

    @Before
    public void makeScan() throws IOException {
        context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        pdf = File.createTempFile("scan", ".pdf", context.getCacheDir());
        recognized = new File(pdf.getPath() + ".ocr");
        PdfDocument document = new PdfDocument();
        addPage(document, 1, "The old teacher walked", "through the garden.");
        addPage(document, 2, "Yaşlı öğretmen bahçede", "yürüyordu.");
        addPage(document, 3, "The End");
        try (OutputStream out = new FileOutputStream(pdf)) {
            document.writeTo(out);
        }
        document.close();
    }

    @After
    public void clean() {
        pdf.delete();
        recognized.delete();
    }

    @Test
    public void readsAllPagesAndOnlyOnce() throws IOException {
        List<Integer> pages = new ArrayList<>();
        String text = read(pages).text;
        Log.i("ScannedPdfTest", text);
        assertTrue(text, text.startsWith("The old teacher walked through the garden."));
        assertTrue(text, text.contains("öğretmen bahçede yürüyordu."));
        assertEquals(Arrays.asList(1, 2, 3), pages);

        pages.clear();
        assertEquals(text, read(pages).text);
        assertTrue(pages.isEmpty());
    }

    @Test
    public void goesOnAfterBeingInterrupted() throws IOException {
        try {
            Documents.read(context, pdf, Book.KIND_PDF, recognized, (page, count) -> {
                if (page == 2) Thread.currentThread().interrupt();
            });
            fail("Not interrupted");
        } catch (InterruptedIOException expected) {
            // The page it was reading is finished and kept.
        }
        List<Integer> pages = new ArrayList<>();
        assertTrue(read(pages).text.contains("garden."));
        assertEquals(Arrays.asList(3), pages);
    }

    private DocumentText read(List<Integer> pages) throws IOException {
        return Documents.read(context, pdf, Book.KIND_PDF, recognized, (page, count) -> pages.add(page));
    }

    // The page is only a picture, as in a scan.
    private static void addPage(PdfDocument document, int number, String... lines) {
        Bitmap picture = Bitmap.createBitmap(1190, 1684, Bitmap.Config.ARGB_8888);
        picture.eraseColor(Color.WHITE);
        Canvas canvas = new Canvas(picture);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTextSize(48);
        for (int i = 0; i < lines.length; i++) canvas.drawText(lines[i], 120, 200 + i * 70, paint);
        PdfDocument.Page page = document.startPage(new PdfDocument.PageInfo.Builder(595, 842, number).create());
        page.getCanvas().scale(0.5f, 0.5f);
        page.getCanvas().drawBitmap(picture, 0, 0, null);
        document.finishPage(page);
    }
}
