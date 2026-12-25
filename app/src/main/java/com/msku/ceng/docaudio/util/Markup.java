package com.msku.ceng.docaudio.util;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * A small, forgiving reader for the XML and XHTML files inside an EPUB. It never fails on bad markup and
 * never loads anything from outside. Names come in lower case and without their namespace prefix.
 */
final class Markup {

    interface Handler {
        void onStart(String name, Map<String, String> attributes);

        void onEnd(String name);

        void onText(String text);
    }

    private static final Map<String, String> ENTITIES = new HashMap<>();

    static {
        // The characters 160 to 255, in order.
        String[] latin = ("nbsp iexcl cent pound curren yen brvbar sect uml copy ordf laquo not shy reg macr deg "
                + "plusmn sup2 sup3 acute micro para middot cedil sup1 ordm raquo frac14 frac12 frac34 iquest "
                + "Agrave Aacute Acirc Atilde Auml Aring AElig Ccedil Egrave Eacute Ecirc Euml Igrave Iacute "
                + "Icirc Iuml ETH Ntilde Ograve Oacute Ocirc Otilde Ouml times Oslash Ugrave Uacute Ucirc Uuml "
                + "Yacute THORN szlig agrave aacute acirc atilde auml aring aelig ccedil egrave eacute ecirc "
                + "euml igrave iacute icirc iuml eth ntilde ograve oacute ocirc otilde ouml divide oslash "
                + "ugrave uacute ucirc uuml yacute thorn yuml").split(" ");
        for (int i = 0; i < latin.length; i++) ENTITIES.put(latin[i], String.valueOf((char) (160 + i)));
        String[] others = {"amp", "&", "lt", "<", "gt", ">", "quot", "\"", "apos", "'",
                "ndash", "\u2013", "mdash", "\u2014", "lsquo", "\u2018", "rsquo", "\u2019", "sbquo", "\u201A",
                "ldquo", "\u201C", "rdquo", "\u201D", "bdquo", "\u201E", "lsaquo", "\u2039", "rsaquo", "\u203A",
                "hellip", "\u2026", "bull", "\u2022", "dagger", "\u2020", "Dagger", "\u2021", "prime", "\u2032",
                "Prime", "\u2033", "trade", "\u2122", "euro", "\u20AC", "ensp", " ", "emsp", " ", "thinsp", " ",
                "zwnj", "\u200C", "zwj", "\u200D", "OElig", "\u0152", "oelig", "\u0153", "Scaron", "\u0160",
                "scaron", "\u0161", "Yuml", "\u0178"};
        for (int i = 0; i < others.length; i += 2) ENTITIES.put(others[i], others[i + 1]);
    }

    private Markup() { }

    static void read(String source, Handler handler) {
        int at = 0;
        int length = source.length();
        while (at < length) {
            int open = source.indexOf('<', at);
            // A "<" that starts no tag is plain text.
            while (open >= 0 && !startsTag(source, open)) open = source.indexOf('<', open + 1);
            if (open < 0) open = length;
            if (open > at) handler.onText(decode(source.substring(at, open)));
            if (open == length) return;

            if (source.startsWith("<!--", open)) {
                at = after(source, "-->", open + 4);
            } else if (source.startsWith("<![CDATA[", open)) {
                int end = source.indexOf("]]>", open);
                handler.onText(source.substring(open + 9, end < 0 ? length : end));
                at = end < 0 ? length : end + 3;
            } else if (source.charAt(open + 1) == '?') {
                at = after(source, "?>", open);
            } else if (source.charAt(open + 1) == '!') {
                at = afterDeclaration(source, open);
            } else {
                at = readTag(source, open, handler);
            }
        }
    }

    private static boolean startsTag(String source, int open) {
        if (open + 1 >= source.length()) return false;
        char next = source.charAt(open + 1);
        return next == '/' || next == '!' || next == '?' || Character.isLetter(next);
    }

    private static int after(String source, String end, int from) {
        int found = source.indexOf(end, from);
        return found < 0 ? source.length() : found + end.length();
    }

    // A doctype can hold declarations of its own between [ and ].
    private static int afterDeclaration(String source, int from) {
        int depth = 0;
        for (int i = from; i < source.length(); i++) {
            char c = source.charAt(i);
            if (c == '[') depth++;
            else if (c == ']') depth--;
            else if (c == '>' && depth <= 0) return i + 1;
        }
        return source.length();
    }

    private static int readTag(String source, int open, Handler handler) {
        int length = source.length();
        boolean closing = source.charAt(open + 1) == '/';
        int at = closing ? open + 2 : open + 1;
        int nameStart = at;
        while (at < length && !isNameEnd(source.charAt(at))) at++;
        String name = localName(source.substring(nameStart, at));
        if (closing) {
            handler.onEnd(name);
            return after(source, ">", at);
        }

        Map<String, String> attributes = new HashMap<>();
        boolean empty = false;
        while (at < length && source.charAt(at) != '>') {
            char c = source.charAt(at);
            if (Character.isWhitespace(c) || c == '/' || c == '=') {
                empty = c == '/' || (empty && c != '=');
                at++;
                continue;
            }
            empty = false;
            int keyStart = at;
            while (at < length && !isNameEnd(source.charAt(at)) && source.charAt(at) != '=') at++;
            String key = localName(source.substring(keyStart, at));
            while (at < length && Character.isWhitespace(source.charAt(at))) at++;
            String value = "";
            if (at < length && source.charAt(at) == '=') {
                at++;
                while (at < length && Character.isWhitespace(source.charAt(at))) at++;
                char quote = at < length ? source.charAt(at) : ' ';
                int valueStart;
                if (quote == '"' || quote == '\'') {
                    valueStart = at + 1;
                    int end = source.indexOf(quote, valueStart);
                    at = end < 0 ? length : end;
                    value = source.substring(Math.min(valueStart, at), at);
                    if (at < length) at++;
                } else {
                    valueStart = at;
                    while (at < length && !Character.isWhitespace(source.charAt(at)) && source.charAt(at) != '>') at++;
                    value = source.substring(valueStart, at);
                }
            }
            attributes.put(key, decode(value));
        }
        at = Math.min(length, at + 1);
        handler.onStart(name, attributes);
        if (empty) {
            handler.onEnd(name);
        } else if (name.equals("script") || name.equals("style")) {
            // Code may hold anything, also things that look like tags.
            while (at < length && !source.regionMatches(true, at, "</" + name, 0, name.length() + 2)) at++;
        }
        return at;
    }

    private static boolean isNameEnd(char c) {
        return Character.isWhitespace(c) || c == '>' || c == '/';
    }

    private static String localName(String name) {
        return name.substring(name.indexOf(':') + 1).toLowerCase(Locale.ROOT);
    }

    private static String decode(String text) {
        int amp = text.indexOf('&');
        if (amp < 0) return text;
        StringBuilder decoded = new StringBuilder(text.length());
        int at = 0;
        while (amp >= 0) {
            decoded.append(text, at, amp);
            at = amp;
            int end = text.indexOf(';', amp);
            String value = end > amp && end - amp <= 10 ? entity(text.substring(amp + 1, end)) : null;
            if (value != null) {
                decoded.append(value);
                at = end + 1;
            } else {
                decoded.append('&');
                at++;
            }
            amp = text.indexOf('&', at);
        }
        return decoded.append(text, at, text.length()).toString();
    }

    private static String entity(String name) {
        if (!name.startsWith("#")) return ENTITIES.get(name);
        try {
            boolean hex = name.startsWith("#x") || name.startsWith("#X");
            int code = hex ? Integer.parseInt(name.substring(2), 16) : Integer.parseInt(name.substring(1));
            return new String(Character.toChars(code));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
