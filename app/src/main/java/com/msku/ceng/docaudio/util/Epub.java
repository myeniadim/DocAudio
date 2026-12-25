package com.msku.ceng.docaudio.util;

import com.msku.ceng.docaudio.data.Chapter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Reads the text and the contents of an EPUB: a zip file with one XHTML file per part of the book. */
public final class Epub {

    /** The text of the book is encrypted (DRM), so only the shop's own app can read it. */
    public static class ProtectedException extends IOException {
        ProtectedException() {
            super("The book is copy protected");
        }
    }

    // Far more than the text of any book; keeps a broken or hostile file from filling the memory.
    private static final int MAX_BYTES = 48 * 1024 * 1024;
    // "Part" and "Chapter". Deeper levels are sections, which would drown the chapters.
    private static final int MAX_LEVEL = 2;

    private static final Pattern MEDIA_FILE = Pattern.compile(
            ".*\\.(jpe?g|png|gif|webp|svg|bmp|css|js|otf|ttf|woff2?|mp3|m4a|mp4|ogg|webm|smil|pdf)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern XML_ENCODING = Pattern.compile("<\\?xml[^>]*encoding=[\"']([^\"']+)[\"']");

    private static final Set<String> BLOCKS = new HashSet<>(Arrays.asList("p", "div", "h1", "h2", "h3", "h4",
            "h5", "h6", "li", "ul", "ol", "dl", "dt", "dd", "blockquote", "section", "article", "aside", "header",
            "footer", "figure", "figcaption", "table", "tr", "pre", "hr", "body", "address", "main", "nav"));
    // Not part of the text. rt and rp repeat how a Japanese word is pronounced.
    private static final Set<String> SKIPPED = new HashSet<>(Arrays.asList("head", "script", "style", "svg",
            "math", "template", "rt", "rp"));

    /** An entry of the book's own contents; the path may end with "#id". */
    private static final class Link {
        final String title, path;

        Link(String title, String path) {
            this.title = title;
            this.path = path;
        }
    }

    private final Map<String, byte[]> files = new HashMap<>();
    private final StringBuilder text = new StringBuilder();
    // Where each file, and each element with an id ("file#id"), starts in the text.
    private final Map<String, Integer> places = new HashMap<>();
    private final Set<String> filesWithoutText = new HashSet<>();

    private Epub() { }

    public static DocumentText read(InputStream in) throws IOException {
        return new Epub().readBook(in);
    }

    private DocumentText readBook(InputStream in) throws IOException {
        unzip(in);
        String packagePath = findPackage();

        Map<String, String> pathById = new HashMap<>();
        List<String> spine = new ArrayList<>();
        // The two kinds of contents: "nav" in EPUB 3, "ncx" in EPUB 2. Many books have both.
        String[] contents = new String[2];
        Markup.read(file(packagePath), new Markup.Handler() {
            @Override
            public void onStart(String name, Map<String, String> attributes) {
                if (name.equals("item")) {
                    String path = resolve(packagePath, attributes.get("href"));
                    pathById.put(attributes.get("id"), path);
                    String properties = " " + attributes.get("properties") + " ";
                    if (properties.contains(" nav ")) contents[0] = path;
                    if ("application/x-dtbncx+xml".equals(attributes.get("media-type"))) contents[1] = path;
                } else if (name.equals("itemref") && !"no".equals(attributes.get("linear"))) {
                    spine.add(attributes.get("idref"));
                }
            }

            @Override
            public void onEnd(String name) { }

            @Override
            public void onText(String part) { }
        });

        Set<String> encrypted = encryptedFiles();
        for (String id : spine) {
            String path = pathById.get(id);
            // The contents page is a list of links, nothing to listen to.
            if (path == null || path.equals(contents[0]) || !files.containsKey(path)) continue;
            if (encrypted.contains(path)) throw new ProtectedException();
            addFile(path);
        }

        List<Link> links = contents[0] == null ? new ArrayList<>() : readNav(contents[0]);
        if (links.isEmpty() && contents[1] != null) links = readNcx(contents[1]);
        return DocumentText.of(text.toString(), chapters(links));
    }

    private void unzip(InputStream in) throws IOException {
        ZipInputStream zip = new ZipInputStream(in);
        byte[] buffer = new byte[16 * 1024];
        int total = 0;
        ZipEntry entry;
        while ((entry = zip.getNextEntry()) != null) {
            if (entry.isDirectory() || MEDIA_FILE.matcher(entry.getName()).matches()) continue;
            ByteArrayOutputStream content = new ByteArrayOutputStream();
            int read;
            while ((read = zip.read(buffer)) != -1) {
                total += read;
                if (total > MAX_BYTES) throw new IOException("The book is too large");
                content.write(buffer, 0, read);
            }
            files.put(entry.getName(), content.toByteArray());
        }
    }

    private String findPackage() throws IOException {
        String[] found = new String[1];
        if (files.containsKey("META-INF/container.xml")) {
            Markup.read(file("META-INF/container.xml"), new Markup.Handler() {
                @Override
                public void onStart(String name, Map<String, String> attributes) {
                    if (name.equals("rootfile") && found[0] == null) found[0] = attributes.get("full-path");
                }

                @Override
                public void onEnd(String name) { }

                @Override
                public void onText(String part) { }
            });
        }
        if (found[0] == null || !files.containsKey(found[0])) throw new IOException("Not an EPUB");
        return found[0];
    }

    // Fonts are often encrypted in books without any protection, so it matters which files are listed.
    private Set<String> encryptedFiles() {
        Set<String> encrypted = new HashSet<>();
        if (!files.containsKey("META-INF/encryption.xml")) return encrypted;
        Markup.read(file("META-INF/encryption.xml"), new Markup.Handler() {
            @Override
            public void onStart(String name, Map<String, String> attributes) {
                if (name.equals("cipherreference")) encrypted.add(resolve("", attributes.get("uri")));
            }

            @Override
            public void onEnd(String name) { }

            @Override
            public void onText(String part) { }
        });
        return encrypted;
    }

    // Adds the text of one XHTML file. Blank lines separate its paragraphs.
    private void addFile(String path) {
        text.append("\n\n");
        int start = text.length();
        places.put(path, start);
        Markup.read(file(path), new Markup.Handler() {
            private String skipping = null;
            private int skipDepth = 0;

            @Override
            public void onStart(String name, Map<String, String> attributes) {
                if (skipping != null) {
                    if (name.equals(skipping)) skipDepth++;
                    return;
                }
                if (SKIPPED.contains(name)) {
                    skipping = name;
                    skipDepth = 1;
                    return;
                }
                if (BLOCKS.contains(name)) text.append("\n\n");
                else if (name.equals("br") || name.equals("td") || name.equals("th")) text.append(' ');
                String id = attributes.get("id");
                if (id == null && name.equals("a")) id = attributes.get("name");
                if (id != null) places.put(path + "#" + id, text.length());
            }

            @Override
            public void onEnd(String name) {
                if (skipping != null) {
                    if (name.equals(skipping) && --skipDepth == 0) skipping = null;
                } else if (BLOCKS.contains(name)) {
                    text.append("\n\n");
                }
            }

            @Override
            public void onText(String part) {
                if (skipping != null) return;
                // Line breaks in the file mean nothing, and soft hyphens would split words for the voice.
                text.append(part.replace("\u00AD", "").replaceAll("\\s+", " "));
            }
        });
        if (isBlank(text.substring(start))) filesWithoutText.add(path);
    }

    private static boolean isBlank(String part) {
        return part.replace('\u00A0', ' ').trim().isEmpty();
    }

    // EPUB 3: nested lists of links inside <nav epub:type="toc">.
    private List<Link> readNav(String navPath) {
        List<Link> links = new ArrayList<>();
        if (!files.containsKey(navPath)) return links;
        Markup.read(file(navPath), new Markup.Handler() {
            private boolean inContents = false;
            private int level = 0;
            private String href = null;
            private final StringBuilder title = new StringBuilder();

            @Override
            public void onStart(String name, Map<String, String> attributes) {
                if (name.equals("nav")) {
                    inContents = (" " + attributes.get("type") + " ").contains(" toc ");
                    level = 0;
                } else if (name.equals("ol")) {
                    level++;
                } else if (name.equals("a") && inContents && level <= MAX_LEVEL) {
                    href = attributes.get("href");
                    title.setLength(0);
                }
            }

            @Override
            public void onEnd(String name) {
                if (name.equals("nav")) inContents = false;
                else if (name.equals("ol")) level--;
                else if (name.equals("a") && href != null) {
                    addLink(links, title.toString(), resolve(navPath, href));
                    href = null;
                }
            }

            @Override
            public void onText(String part) {
                if (href != null) title.append(part);
            }
        });
        return links;
    }

    // EPUB 2: nested <navPoint> elements, each with a label and then the file it points to.
    private List<Link> readNcx(String ncxPath) {
        List<Link> links = new ArrayList<>();
        if (!files.containsKey(ncxPath)) return links;
        Markup.read(file(ncxPath), new Markup.Handler() {
            private int level = 0;
            private boolean inLabel = false;
            private final StringBuilder title = new StringBuilder();

            @Override
            public void onStart(String name, Map<String, String> attributes) {
                if (name.equals("navpoint")) {
                    level++;
                } else if (name.equals("navlabel")) {
                    inLabel = true;
                    title.setLength(0);
                } else if (name.equals("content") && level >= 1 && level <= MAX_LEVEL) {
                    addLink(links, title.toString(), resolve(ncxPath, attributes.get("src")));
                }
            }

            @Override
            public void onEnd(String name) {
                if (name.equals("navpoint")) level--;
                else if (name.equals("navlabel")) inLabel = false;
            }

            @Override
            public void onText(String part) {
                if (inLabel) title.append(part);
            }
        });
        return links;
    }

    private static void addLink(List<Link> links, String title, String path) {
        String clean = title.replace("\u00AD", "").replaceAll("[\\s\u00A0]+", " ").trim();
        if (!clean.isEmpty()) links.add(new Link(clean, path));
    }

    private List<Chapter> chapters(List<Link> links) {
        List<Chapter> chapters = new ArrayList<>();
        for (Link link : links) {
            int hash = link.path.indexOf('#');
            String path = hash < 0 ? link.path : link.path.substring(0, hash);
            // A cover or another page with only a picture has nothing to read.
            if (filesWithoutText.contains(path)) continue;
            Integer place = places.get(link.path);
            if (place == null) place = places.get(path);
            if (place == null) continue;
            Chapter chapter = new Chapter();
            chapter.title = link.title;
            chapter.startOffset = place;
            chapters.add(chapter);
        }
        return chapters;
    }

    private String file(String path) {
        byte[] bytes = files.get(path);
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF
                || bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xFE) {
            return new String(bytes, StandardCharsets.UTF_16);
        }
        Charset charset = StandardCharsets.UTF_8;
        String start = new String(bytes, 0, Math.min(bytes.length, 200), StandardCharsets.ISO_8859_1);
        Matcher declared = XML_ENCODING.matcher(start);
        if (declared.find()) {
            try {
                charset = Charset.forName(declared.group(1));
            } catch (IllegalArgumentException ignored) {
                // Unknown name: UTF-8 is what the format asks for.
            }
        }
        String content = new String(bytes, charset);
        return content.startsWith("\uFEFF") ? content.substring(1) : content;
    }

    /** The path inside the zip that a link in the file at base points to. A "#id" stays at the end. */
    static String resolve(String base, String href) {
        if (href == null) return "";
        int hash = href.indexOf('#');
        String target = percentDecode(hash < 0 ? href : href.substring(0, hash));
        String id = hash < 0 ? "" : "#" + percentDecode(href.substring(hash + 1));
        if (target.isEmpty()) return base + id;
        String full = target.startsWith("/") ? target : base.substring(0, base.lastIndexOf('/') + 1) + target;
        List<String> parts = new ArrayList<>();
        for (String part : full.split("/")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (!part.equals("..")) parts.add(part);
            else if (!parts.isEmpty()) parts.remove(parts.size() - 1);
        }
        return String.join("/", parts) + id;
    }

    private static String percentDecode(String text) {
        if (text.indexOf('%') < 0) return text;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream decoded = new ByteArrayOutputStream();
        for (int i = 0; i < bytes.length; i++) {
            if (bytes[i] == '%' && i + 2 < bytes.length) {
                int high = Character.digit(bytes[i + 1], 16);
                int low = Character.digit(bytes[i + 2], 16);
                if (high >= 0 && low >= 0) {
                    decoded.write(high * 16 + low);
                    i += 2;
                    continue;
                }
            }
            decoded.write(bytes[i]);
        }
        return new String(decoded.toByteArray(), StandardCharsets.UTF_8);
    }
}
