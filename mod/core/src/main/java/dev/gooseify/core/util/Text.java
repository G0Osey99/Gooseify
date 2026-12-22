package dev.gooseify.core.util;

import java.util.Locale;

/** Small text helpers. */
public final class Text {
    public static final char SIGN = '\u00a7';
    private static final String KEY_JUNK = " \t\r\n\"'`";
    private static final int CHAT_LIMIT = 100;

    private Text() {}

    /** Without section-sign colour codes. A sign with nothing after it stays. */
    public static String stripColors(String s) {
        if (s.indexOf(SIGN) < 0) return s;
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); ++i) {
            if (s.charAt(i) == SIGN && i + 1 < s.length()) ++i;
            else out.append(s.charAt(i));
        }
        return out.toString();
    }

    public static String lower(String s) {
        return s.toLowerCase(Locale.ROOT);
    }

    /** The first max characters at most, without cutting one in half. */
    public static String cut(String s, int max) {
        if (s.length() <= max) return s;
        int end = max > 0 && Character.isHighSurrogate(s.charAt(max - 1)) ? max - 1 : max;
        return s.substring(0, end);
    }

    public static String trimKey(String s) {
        int a = 0, b = s.length();
        while (a < b && KEY_JUNK.indexOf(s.charAt(a)) >= 0) ++a;
        while (b > a && KEY_JUNK.indexOf(s.charAt(b - 1)) >= 0) --b;
        return s.substring(a, b);
    }

    /**
     * What may be sent to the server as chat: without colour signs and control characters, which it disconnects you
     * for, or characters outside the basic plane (emoji); at most 100 characters. "" if nothing is left.
     */
    public static String sendable(String text) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length() && out.length() < CHAT_LIMIT; ++i) {
            char c = text.charAt(i);
            if (c >= 0x20 && c != 0x7F && c != SIGN && !Character.isSurrogate(c)) out.append(c);
        }
        String trimmed = out.toString().strip();
        // "/ac " with nothing after it says nothing either.
        return trimmed.equals("/ac") || trimmed.equals("/shout") ? "" : trimmed;
    }
}
