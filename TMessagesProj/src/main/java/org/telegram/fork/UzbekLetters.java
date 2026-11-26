package org.telegram.fork;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Writes the Uzbek language pack in the new alphabet: o‘ → ö, g‘ → ğ, sh → ş, ch → ç. The pack on disk stays as the
 * server sent it, so updates keep arriving; only the strings in memory are rewritten.
 */
public final class UzbekLetters {

    /** Parts that are not words: links, addresses, mentions, tags and format specifiers. */
    private static final Pattern KEEP = Pattern.compile(
            "(?:https?|tg)://\\S+|www\\.\\S+|[\\w.+-]+@[\\w-]+\\.\\w+|@\\w+|<[^<>]*>|\\]\\([^)]*\\)"
                    + "|[A-Za-z0-9_-]+\\.(?:org|com|me|dog|io|net|uz)\\b(?:/\\S*)?|%(?:\\d+\\$)?[a-zA-Z]|\\bun\\d\\b");

    /** Names that keep their spelling, also with an Uzbek ending. */
    private static final String[] NAMES = {"chrome", "chatgpt", "touch", "snapchat", "shazam", "photoshop"};

    private UzbekLetters() {
    }

    /** Rewrites the values in place when {@code languageCode} is an Uzbek one. */
    public static void apply(String languageCode, Map<String, String> values) {
        if (languageCode == null || values == null || !languageCode.toLowerCase(Locale.ROOT).startsWith("uz")) {
            return;
        }
        for (Map.Entry<String, String> entry : values.entrySet()) {
            // date and time patterns are not text
            if (!entry.getKey().startsWith("formatter")) {
                entry.setValue(convert(entry.getValue()));
            }
        }
    }

    public static String convert(String text) {
        if (text == null) {
            return null;
        }
        StringBuilder out = new StringBuilder(text.length());
        boolean[] quoteOpen = {false};
        Matcher keep = KEEP.matcher(text);
        int from = 0;
        while (keep.find()) {
            part(text, from, keep.start(), out, quoteOpen);
            out.append(text, keep.start(), keep.end());
            from = keep.end();
        }
        part(text, from, text.length(), out, quoteOpen);
        return out.toString();
    }

    private static void part(String text, int from, int to, StringBuilder out, boolean[] quoteOpen) {
        int i = from;
        while (i < to) {
            char c = text.charAt(i);
            if (!isLetter(c)) {
                if (isApostrophe(c)) {
                    // standing before a word it is a quotation mark, not part of a letter
                    quoteOpen[0] = i + 1 < text.length() && isLetter(text.charAt(i + 1));
                }
                out.append(c);
                i++;
                continue;
            }
            int end = i;
            while (end < to && (isLetter(text.charAt(end)) || isApostrophe(text.charAt(end)))) {
                end++;
            }
            word(text.substring(i, end), out, quoteOpen);
            i = end;
        }
    }

    private static void word(String word, StringBuilder out, boolean[] quoteOpen) {
        boolean foreign = isForeign(word.toLowerCase(Locale.ROOT));
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            char next = i + 1 < word.length() ? word.charAt(i + 1) : 0;
            char replaced = 0;
            if (!foreign && isApostrophe(next)) {
                boolean closesQuote = i + 2 == word.length() && quoteOpen[0];
                if (!closesQuote) {
                    replaced = c == 'o' ? 'ö' : c == 'O' ? 'Ö' : c == 'g' ? 'ğ' : c == 'G' ? 'Ğ' : 0;
                }
            }
            if (!foreign && (next == 'h' || next == 'H')) {
                replaced = c == 's' ? 'ş' : c == 'S' ? 'Ş' : c == 'c' ? 'ç' : c == 'C' ? 'Ç' : replaced;
            }
            if (replaced != 0) {
                out.append(replaced);
                i++;
                continue;
            }
            if (isApostrophe(c) && i == word.length() - 1) {
                quoteOpen[0] = false;
            }
            out.append(c);
        }
    }

    /** Uzbek has no w, and no c outside ch. */
    private static boolean isForeign(String lower) {
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            if (c == 'w' || c == 'c' && (i + 1 == lower.length() || lower.charAt(i + 1) != 'h')) {
                return true;
            }
        }
        for (String name : NAMES) {
            if (lower.startsWith(name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isApostrophe(char c) {
        return c == '\'' || c == '`' || c == '´' || c == 'ʻ' || c == 'ʼ' || c == '‘' || c == '’' || c == '′';
    }

    private static boolean isLetter(char c) {
        // the modifier apostrophes count as letters in Unicode
        return Character.isLetter(c) && !isApostrophe(c);
    }
}
