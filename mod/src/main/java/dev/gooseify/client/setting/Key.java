package dev.gooseify.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.util.Locale;
import java.util.function.BooleanSupplier;

/** A key or mouse button, in Minecraft's numbering: mouse buttons are -100 and up, 0 is none. */
public final class Key extends Setting<Integer> {
    public static final int NONE = 0;
    /** From here on it's a character, for keys on some keyboards that have no number. There's no asking if one is down. */
    private static final int CHARACTERS = 256;

    private static int test;
    private boolean inGame = true, inReplays;

    public Key(String id, String name, int initial) {
        super(id, name, initial);
    }

    public boolean down() {
        return down(value);
    }

    public static boolean down(int code) {
        if (code == NONE) return false;
        if (code == test) return true;
        if (code >= CHARACTERS) return false;
        return code < 0 ? Mouse.isButtonDown(code + 100) : Keyboard.isKeyDown(code);
    }

    /** Lets a test hold one key down. None lets it go. */
    public static void test(int code) {
        test = code;
    }

    public boolean matches(int code) {
        return value != NONE && value == code;
    }

    public static String label(int code) {
        if (code == NONE) return "None";
        if (code < 0) {
            return switch (code) {
                case -100 -> "Left click";
                case -99 -> "Right click";
                case -98 -> "Middle click";
                default -> "Mouse " + (code + 101);
            };
        }
        if (code >= CHARACTERS) return String.valueOf((char) (code - CHARACTERS)).toUpperCase(Locale.ROOT);
        String name = Keyboard.getKeyName(code);
        if (name == null) return "Key " + code;
        return switch (name) {
            case "RSHIFT" -> "Right Shift";
            case "LSHIFT" -> "Left Shift";
            case "RCONTROL" -> "Right Ctrl";
            case "LCONTROL" -> "Left Ctrl";
            case "RMENU" -> "Right Alt";
            case "LMENU" -> "Left Alt";
            case "LMETA" -> "Left Cmd";
            case "RMETA" -> "Right Cmd";
            case "PRIOR" -> "Page Up";
            case "NEXT" -> "Page Down";
            case "GRAVE" -> "`";
            case "CAPITAL" -> "Caps Lock";
            case "LEFT", "RIGHT", "UP", "DOWN" -> name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT) + " arrow";
            case "COMMA" -> ",";
            case "PERIOD" -> ".";
            default -> name.length() == 1 ? name : name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
        };
    }

    public Key about(String text) {
        setAbout(text);
        return this;
    }

    public Key group(String title) {
        setGroup(title);
        return this;
    }

    /** For watching a replay, and for playing too if it says so. Keys that are never for the same moment can be the same. */
    public Key inReplays(boolean inGameToo) {
        inReplays = true;
        inGame = inGameToo;
        return this;
    }

    public boolean isInGame() {
        return inGame;
    }

    public boolean isInReplays() {
        return inReplays;
    }

    public Key when(BooleanSupplier shown) {
        setShown(shown);
        return this;
    }

    @Override
    public JsonElement save() {
        return new JsonPrimitive(value);
    }

    @Override
    public void load(JsonElement json) {
        set(json.getAsInt());
    }
}
