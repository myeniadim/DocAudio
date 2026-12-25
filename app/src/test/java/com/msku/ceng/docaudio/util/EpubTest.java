package com.msku.ceng.docaudio.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.msku.ceng.docaudio.data.Chapter;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class EpubTest {

    private final Map<String, String> files = new LinkedHashMap<>();

    private void book(String manifest, String spine) {
        files.put("META-INF/container.xml", "<?xml version=\"1.0\"?><container><rootfiles>"
                + "<rootfile full-path=\"OEBPS/book.opf\"/></rootfiles></container>");
        files.put("OEBPS/book.opf", "<opf:package xmlns:opf=\"x\"><opf:manifest>" + manifest
                + "</opf:manifest><opf:spine>" + spine + "</opf:spine></opf:package>");
    }

    private static String item(String id, String href, String more) {
        return "<opf:item id=\"" + id + "\" href=\"" + href + "\" " + more + "/>";
    }

    private static String ref(String id) {
        return "<opf:itemref idref=\"" + id + "\"/>";
    }

    private static String page(String body) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?><!DOCTYPE html><html><head><title>Not read</title>"
                + "<style>p > a { color: red }</style></head><body>" + body + "</body></html>";
    }

    private DocumentText read() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Map.Entry<String, String> file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return Epub.read(new ByteArrayInputStream(bytes.toByteArray()));
    }

    private static String textAt(DocumentText book, int chapter, int length) {
        Chapter found = book.chapters.get(chapter);
        return book.text.substring(found.startOffset, found.startOffset + length);
    }

    @Test
    public void readsTheFilesInTheOrderOfTheSpine() throws IOException {
        book(item("b", "two.xhtml", "") + item("a", "my%20one.xhtml", ""), ref("a") + ref("b"));
        files.put("OEBPS/two.xhtml", page("<p>Second.</p>"));
        files.put("OEBPS/my one.xhtml", page("<h1>Title</h1>\n<p>Caf&eacute; &amp;\n  <i>tea</i>&#x2026;<br/>ex\u00ADtra</p>"));
        DocumentText book = read();
        assertEquals("Title\n\nCaf\u00E9 & tea\u2026 extra\n\nSecond.", book.text);
        assertTrue(book.chapters.isEmpty());
    }

    @Test
    public void chaptersFromEpub3Contents() throws IOException {
        book(item("nav", "nav.xhtml", "properties=\"nav\"") + item("c", "cover.xhtml", "")
                + item("a", "text/a.xhtml", ""), ref("c") + ref("nav") + ref("a"));
        files.put("OEBPS/cover.xhtml", page("<img src=\"c.jpg\"/>"));
        files.put("OEBPS/text/a.xhtml", page("<h1>One</h1><p>First.</p><h1 id=\"two\">Two</h1><p>Next.</p>"));
        files.put("OEBPS/nav.xhtml", page("<nav epub:type=\"toc\"><ol><li><a href=\"cover.xhtml\">Cover</a></li>"
                + "<li><a href=\"text/a.xhtml\">Chapter <b>one</b></a><ol><li><a href=\"text/a.xhtml#two\">Chapter two</a>"
                + "<ol><li><a href=\"text/a.xhtml#two\">Too deep</a></li></ol></li></ol></li></ol></nav>"
                + "<nav epub:type=\"landmarks\"><ol><li><a href=\"text/a.xhtml\">Start</a></li></ol></nav>"));
        DocumentText book = read();
        assertEquals("One\n\nFirst.\n\nTwo\n\nNext.", book.text);
        assertEquals(2, book.chapters.size());
        assertEquals("Chapter one", book.chapters.get(0).title);
        assertEquals("One", textAt(book, 0, 3));
        assertEquals("Chapter two", book.chapters.get(1).title);
        assertEquals("Two", textAt(book, 1, 3));
        assertEquals(1, book.chapters.get(1).position);
    }

    @Test
    public void chaptersFromEpub2Contents() throws IOException {
        book(item("ncx", "toc.ncx", "media-type=\"application/x-dtbncx+xml\"") + item("a", "a.html", "")
                + item("b", "b.html", ""), ref("a") + ref("b"));
        files.put("OEBPS/a.html", page("<p>First.</p>"));
        files.put("OEBPS/b.html", page("<p>Second.</p>"));
        files.put("OEBPS/toc.ncx", "<ncx><docTitle><text>Book</text></docTitle><navMap>"
                + "<navPoint><navLabel><text>One</text></navLabel><content src=\"a.html\"/></navPoint>"
                + "<navPoint><navLabel><text>Two</text></navLabel><content src=\"b.html#missing\"/></navPoint>"
                + "<navPoint><navLabel><text>Gone</text></navLabel><content src=\"c.html\"/></navPoint>"
                + "</navMap></ncx>");
        DocumentText book = read();
        assertEquals(2, book.chapters.size());
        assertEquals("One", book.chapters.get(0).title);
        assertEquals("Second.", textAt(book, 1, 7));
    }

    @Test
    public void refusesProtectedBooksButNotEncryptedFonts() throws IOException {
        book(item("a", "a.html", ""), ref("a"));
        files.put("OEBPS/a.html", page("<p>Text.</p>"));
        String encryption = "<encryption><enc:EncryptedData><enc:CipherReference URI=\"%s\"/></enc:EncryptedData></encryption>";
        files.put("META-INF/encryption.xml", encryption.replace("%s", "OEBPS/font.otf"));
        assertEquals("Text.", read().text);
        files.put("META-INF/encryption.xml", encryption.replace("%s", "OEBPS/a.html"));
        assertThrows(Epub.ProtectedException.class, this::read);
    }

    @Test
    public void refusesOtherZipFiles() {
        files.put("hello.txt", "Hello");
        assertThrows(IOException.class, this::read);
    }

    @Test
    public void survivesBrokenMarkup() throws IOException {
        book(item("a", "a.html", ""), ref("a"));
        files.put("OEBPS/a.html", "<body><p>1 < 2 & 3 &unknown; <script>if (a<b) x('<p>')</script>ok<p class=x>end<br");
        assertEquals("1 < 2 & 3 &unknown; ok\n\nend", read().text);
    }

    @Test
    public void resolvesLinks() {
        assertEquals("OEBPS/a.html#x", Epub.resolve("OEBPS/nav/toc.html", "../a.html#x"));
        assertEquals("a b.html", Epub.resolve("book.opf", "./a%20b.html"));
        assertEquals("OEBPS/a.html#x", Epub.resolve("OEBPS/a.html", "#x"));
    }
}
