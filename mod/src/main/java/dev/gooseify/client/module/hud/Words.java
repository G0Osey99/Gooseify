package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Icons;

import java.util.Locale;

/** Small pieces of text the HUDs share. */
final class Words {
    private static final String[] COMPASS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final int[] ROMAN = {100, 90, 50, 40, 10, 9, 5, 4, 1};
    private static final String[] NUMERALS = {"C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};

    private Words() {
    }

    /** 1:05, or 1:01:05 from an hour up. */
    static String time(long seconds) {
        long s = Math.max(0, seconds);
        String rest = two(s % 60);
        return s < 3600 ? s / 60 + ":" + rest : s / 3600 + ":" + two(s / 60 % 60) + ":" + rest;
    }

    static String two(long number) {
        return number < 10 ? "0" + number : Long.toString(number);
    }

    /** The time of day, with AM or PM on a 12-hour clock. */
    static String clock(int hour, int minute, int second, boolean twelve, boolean seconds) {
        String tail = ":" + two(minute) + (seconds ? ":" + two(second) : "");
        if (!twelve) return two(hour) + tail;
        return (hour % 12 == 0 ? 12 : hour % 12) + tail + (hour < 12 ? " AM" : " PM");
    }

    static String roman(int number) {
        if (number < 1 || number > 399) return Integer.toString(number);
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < ROMAN.length; i++) {
            while (number >= ROMAN[i]) {
                text.append(NUMERALS[i]);
                number -= ROMAN[i];
            }
        }
        return text.toString();
    }

    /** "Speed II". The first level has no number, as in the inventory. */
    static String effect(String name, int amplifier) {
        // The amplifier arrives as a signed byte.
        int level = (amplifier & 255) + 1;
        return level == 1 ? name : name + " " + roman(level);
    }

    /** Minecraft's yaw as a compass heading: 0 north, 90 east. */
    static float heading(float yaw) {
        float turned = (yaw + 180) % 360;
        return turned < 0 ? turned + 360 : turned;
    }

    static String compass(float heading) {
        return COMPASS[Math.round(heading / 45) & 7];
    }

    /** Shortest turn from one heading to another, from -180 to 180. */
    static float turn(float from, float to) {
        float turn = (to - from) % 360;
        return turn > 180 ? turn - 360 : turn < -180 ? turn + 360 : turn;
    }

    /** A key or mouse button, short enough for a key cap. Takes Minecraft's number for it and LWJGL's name. */
    static String key(int code, String name) {
        if (code < 0) {
            return switch (code) {
                case -100 -> "LMB";
                case -99 -> "RMB";
                case -98 -> "MMB";
                default -> "M" + (code + 101);
            };
        }
        if (name == null) return "";
        return switch (name) {
            case "LSHIFT", "RSHIFT" -> "Shift";
            case "LCONTROL", "RCONTROL" -> "Ctrl";
            case "LMENU", "RMENU" -> "Alt";
            case "LMETA", "RMETA" -> "Cmd";
            case "CAPITAL" -> "Caps";
            case "RETURN" -> "Enter";
            case "UP" -> String.valueOf(Icons.ARROW_UP);
            case "DOWN" -> String.valueOf(Icons.ARROW_DOWN);
            case "LEFT" -> String.valueOf(Icons.ARROW_LEFT);
            case "RIGHT" -> String.valueOf(Icons.ARROW_RIGHT);
            case "COMMA" -> ",";
            case "PERIOD" -> ".";
            case "SLASH" -> "/";
            case "BACKSLASH" -> "\\";
            case "SEMICOLON" -> ";";
            case "APOSTROPHE" -> "'";
            case "LBRACKET" -> "[";
            case "RBRACKET" -> "]";
            case "MINUS" -> "-";
            case "EQUALS" -> "=";
            case "GRAVE" -> "`";
            default -> name.startsWith("NUMPAD") && name.length() == 7 ? "N" + name.charAt(6)
                    : name.length() <= 2 ? name : name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
        };
    }
}
