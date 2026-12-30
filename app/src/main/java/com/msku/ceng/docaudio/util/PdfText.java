package com.msku.ceng.docaudio.util;

import com.msku.ceng.docaudio.data.Chapter;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline;
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem;
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import java.io.IOException;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

/** Reads the text of a PDF, and its chapters from the bookmarks when it has them. */
final class PdfText {

    // Chapters and what is directly below them, as for an EPUB.
    private static final int MAX_LEVEL = 2;
    // Some files have bookmarks that point back to themselves.
    private static final int MAX_CHAPTERS = 1000;

    private PdfText() { }

    static DocumentText read(PDDocument document) throws IOException {
        StringWriter out = new StringWriter();
        int[] pageStarts = new int[document.getNumberOfPages() + 1];
        PDFTextStripper stripper = new PDFTextStripper() {
            @Override
            protected void startPage(PDPage page) {
                pageStarts[getCurrentPageNo() - 1] = out.getBuffer().length();
            }
        };
        stripper.writeText(document, out);
        String raw = out.toString();
        pageStarts[pageStarts.length - 1] = raw.length();
        return withChapters(document, raw, pageStarts);
    }

    /** @param pageStarts where each page starts in the raw text, and the end of the text after the last one */
    static DocumentText withChapters(PDDocument document, String raw, int[] pageStarts) {
        List<Chapter> chapters = new ArrayList<>();
        try {
            PDDocumentOutline outline = document.getDocumentCatalog().getDocumentOutline();
            if (outline != null) addChapters(document, outline, 1, raw, pageStarts, chapters);
        } catch (RuntimeException e) {
            // Damaged bookmarks must not keep the text from being read.
            chapters.clear();
        }
        return DocumentText.of(raw, chapters);
    }

    private static void addChapters(PDDocument document, PDOutlineNode parent, int level, String raw,
                                    int[] pageStarts, List<Chapter> chapters) {
        for (PDOutlineItem item : parent.children()) {
            if (chapters.size() >= MAX_CHAPTERS) return;
            int page = pageIndex(document, item);
            String title = item.getTitle() == null ? "" : item.getTitle().replaceAll("[\\s\u00A0]+", " ").trim();
            if (page >= 0 && !title.isEmpty()) {
                Chapter chapter = new Chapter();
                chapter.title = title;
                chapter.page = page + 1;
                chapter.startOffset = findTitle(raw, pageStarts[page], pageStarts[page + 1], title);
                chapters.add(chapter);
            }
            if (level < MAX_LEVEL) addChapters(document, item, level + 1, raw, pageStarts, chapters);
        }
    }

    private static int pageIndex(PDDocument document, PDOutlineItem item) {
        try {
            PDPage page = item.findDestinationPage(document);
            return page == null ? -1 : document.getPages().indexOf(page);
        } catch (IOException e) {
            return -1;
        }
    }

    /**
     * A bookmark only names a page. The chapter starts at its title if that is on the page, otherwise at
     * the top. White space and capitals may differ between the two.
     */
    static int findTitle(String raw, int from, int to, String title) {
        for (int start = from; start < to; start++) {
            if (Character.isWhitespace(raw.charAt(start))) continue;
            int at = start, matched = 0;
            while (matched < title.length()) {
                if (Character.isWhitespace(title.charAt(matched))) {
                    matched++;
                } else if (at < to && Character.isWhitespace(raw.charAt(at))) {
                    at++;
                } else if (at < to && Character.toLowerCase(raw.charAt(at))
                        == Character.toLowerCase(title.charAt(matched))) {
                    at++;
                    matched++;
                } else {
                    break;
                }
            }
            if (matched == title.length()) return start;
        }
        return from;
    }
}
