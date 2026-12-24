package dev.gooseify.client.ui;

import net.minecraft.client.options.GameOptions;
import net.minecraft.client.options.GameOptions.Option;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The game can't make a GameOptions to compare with, but here there are no keys to break. */
class DefaultsTest {
    private final GameOptions untouched = new GameOptions();

    @Test
    void slidersStartWhereMinecraftHasThem() {
        for (Option option : List.of(Option.FOV, Option.SENSITIVITY, Option.CHAT_OPACITY, Option.CHAT_SCALE, Option.CHAT_WIDTH, Option.CHAT_HEIGHT_FOCUSED, Option.CHAT_HEIGHT_UNFOCUSED)) {
            assertEquals(untouched.getFloat(option), Defaults.of(option), option.name());
        }
    }

    @Test
    void switchesStartAsMinecraftHasThem() {
        for (Option option : List.of(Option.CHAT_COLOR, Option.CHAT_LINKS, Option.CHAT_LINKS_PROMPT, Option.SNOOPER_ENABLED, Option.INVERT_MOUSE, Option.TOUCHSCREEN, Option.REDUCED_DEBUG_INFO, Option.FORCE_UNICODE_FONT)) {
            assertEquals(untouched.getBoolean(option), Defaults.on(option), option.name());
        }
    }
}
