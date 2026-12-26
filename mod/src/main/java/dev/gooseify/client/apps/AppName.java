package dev.gooseify.client.apps;

import java.util.Locale;
import java.util.regex.Pattern;

/** What to call an app. */
final class AppName {
    private static final int LONGEST = 40;
    /** What apps made with a toolkit are called if nobody changed it. */
    private static final Pattern TOOLKIT = Pattern.compile("electron|nw\\.js|application|app|.* platform binary|.*\\.exe", Pattern.CASE_INSENSITIVE);
    /** Minecraft would take what comes after § for a colour. */
    private static final Pattern UNSEEN = Pattern.compile("[\\p{Cntrl}\\p{Cf}§®™©]");

    private AppName() {
    }

    /** From an exe's file name, with or without its folder. */
    static String id(String exe) {
        String file = exe.substring(Math.max(exe.lastIndexOf('\\'), exe.lastIndexOf('/')) + 1).toLowerCase(Locale.ROOT);
        return file.endsWith(".exe") ? file.substring(0, file.length() - 4) : file;
    }

    /** @param description what the exe says about itself, or null */
    static String of(String exe, String description) {
        String said = description == null ? "" : tidy(description);
        boolean sensible = said.length() <= LONGEST && said.codePoints().anyMatch(Character::isLetter) && !TOOLKIT.matcher(said).matches();
        return sensible ? said : fromFile(exe);
    }

    private static String fromFile(String exe) {
        String file = exe.substring(Math.max(exe.lastIndexOf('\\'), exe.lastIndexOf('/')) + 1);
        if (file.toLowerCase(Locale.ROOT).endsWith(".exe")) file = file.substring(0, file.length() - 4);
        String name = tidy(file.replaceAll("[_.-]+", " "));
        if (name.isEmpty()) return file;
        // Only what is all in lower case: VRChat and iTunes mean it.
        if (name.equals(name.toLowerCase(Locale.ROOT))) name = Pattern.compile("(^| )\\p{L}").matcher(name).replaceAll(m -> m.group().toUpperCase(Locale.ROOT));
        return name.length() <= LONGEST ? name : name.substring(0, LONGEST).strip();
    }

    private static String tidy(String text) {
        return UNSEEN.matcher(text).replaceAll("").replaceAll("\\s+", " ").strip();
    }
}
