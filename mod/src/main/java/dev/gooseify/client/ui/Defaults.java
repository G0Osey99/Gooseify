package dev.gooseify.client.ui;

import net.minecraft.client.options.GameOptions.Option;

/**
 * What Minecraft's own options are before anyone changes them. A new GameOptions would know, but it would also make every
 * key a second time, and those would get the presses.
 */
final class Defaults {
    private Defaults() {
    }

    static float of(Option option) {
        return switch (option) {
            case FOV -> 70;
            case SENSITIVITY -> 0.5f;
            case CHAT_OPACITY, CHAT_SCALE, CHAT_WIDTH, CHAT_HEIGHT_FOCUSED -> 1;
            case CHAT_HEIGHT_UNFOCUSED -> 0.44366196f;
            default -> throw new IllegalArgumentException(option.name());
        };
    }

    static boolean on(Option option) {
        return switch (option) {
            case CHAT_COLOR, CHAT_LINKS, CHAT_LINKS_PROMPT, SNOOPER_ENABLED -> true;
            case INVERT_MOUSE, TOUCHSCREEN, REDUCED_DEBUG_INFO, FORCE_UNICODE_FONT -> false;
            default -> throw new IllegalArgumentException(option.name());
        };
    }
}
