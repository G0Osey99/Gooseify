package dev.gooseify.client.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resource.language.I18n;

import java.util.HashMap;
import java.util.Map;

/** Minecraft's own words, in the player's language, written the way ours are. */
final class Words {
    private static final Map<String, String> CACHE = new HashMap<>();
    private static String language = "";

    private Words() {
    }

    /** "Music & Sounds..." as "Music & sounds". */
    static String of(String key) {
        String now = Minecraft.getInstance().options.language;
        if (!now.equals(language)) {
            CACHE.clear();
            language = now;
        }
        return CACHE.computeIfAbsent(key, k -> label(I18n.translate(k), english()));
    }

    /** A sentence, or anything with a value in it, as it is. */
    static String say(String key, Object... values) {
        return I18n.translate(key, values);
    }

    /** After the language or a resource pack changed. */
    static void forget() {
        CACHE.clear();
    }

    static boolean english() {
        return Minecraft.getInstance().options.language.startsWith("en");
    }

    static String label(String text, boolean english) {
        String clean = plain(text, english).strip().replaceAll("(\\.\\.\\.|\u2026|:|\uff1a)$", "").strip();
        // OFF, ON and AMPLIFIED, but not LAN or FOV.
        if (english && (clean.length() == 2 || clean.length() > 3 || clean.equals("OFF")) && clean.chars().allMatch(Character::isUpperCase)) {
            return clean.charAt(0) + clean.substring(1).toLowerCase(java.util.Locale.ROOT);
        }
        return clean;
    }

    /** Without colour codes and, in English, in sentence case like the rest of our menus. */
    static String plain(String text) {
        return plain(text, english());
    }

    private static String plain(String text, boolean english) {
        String clean = text.replaceAll("\u00a7.", "");
        return english ? sentenceCase(clean) : clean;
    }

    /** Why a connection failed, for a player instead of a programmer. */
    static String failure(String reason, boolean english) {
        if (english) {
            String low = reason.toLowerCase(java.util.Locale.ROOT);
            if (low.contains("connection refused")) return "The server isn't running, or its address is wrong";
            if (low.contains("unknown host") || low.contains("unknownhostexception")) return "There's no server at this address";
            if (low.contains("timed out") || low.contains("timeoutexception")) return "The server didn't answer in time";
            if (low.contains("unreachable") || low.contains("no route to host")) return "Your computer can't get to the server. Check your internet connection";
        }
        return reason.replaceAll("(?:[A-Za-z_][\\w$]*\\.)+[\\w$]*(?:Exception|Error)(?:: ?|$)", "").strip();
    }

    /** "argentum.options.value.shadows_only" as "Shadows only". */
    static String fromKey(String key) {
        String last = key.substring(key.lastIndexOf('.') + 1).replace('_', ' ');
        return last.isEmpty() ? key : Character.toUpperCase(last.charAt(0)) + last.substring(1);
    }

    /** "Use Faster End Portals" as "Use faster end portals". Names written another way, like VSync and OpenGL, stay. */
    static String sentenceCase(String text) {
        StringBuilder out = new StringBuilder(text);
        for (int i = 1; i < text.length(); i++) {
            char before = text.charAt(i - 1);
            if (before != ' ' && before != '-' && before != '/' || !Character.isUpperCase(text.charAt(i))) continue;
            int end = i + 1;
            while (end < text.length() && Character.isLowerCase(text.charAt(end))) end++;
            boolean word = (end > i + 1 || text.startsWith("A ", i)) && (end == text.length() || !Character.isLetterOrDigit(text.charAt(end)));
            // A new sentence keeps its capital.
            boolean starts = i > 1 && before == ' ' && ".!?".indexOf(text.charAt(i - 2)) >= 0;
            if (word && !starts && !text.startsWith("Realms", i)) out.setCharAt(i, Character.toLowerCase(text.charAt(i)));
        }
        return out.toString();
    }

    static String firstSentence(String text) {
        int end = text.indexOf(". ");
        return (end < 0 ? text : text.substring(0, end)).replaceAll("\\.$", "");
    }
}
