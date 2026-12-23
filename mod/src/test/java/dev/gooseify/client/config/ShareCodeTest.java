package dev.gooseify.client.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.module.pvp.PvpMods;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Picks;
import dev.gooseify.client.setting.Setting;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Text;
import net.minecraft.Bootstrap;
import org.junit.jupiter.api.Test;

import java.nio.BufferUnderflowException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShareCodeTest {
    /** A new setting without a number would be left out of codes without a word. */
    @Test
    void everythingThatCanBeChangedHasANumber() {
        Map<String, ShareCode.Line> known = new HashMap<>();
        for (ShareCode.Line line : ShareCode.LINES) assertNull(known.put(key(line), line), "Twice in share-codes.txt: " + key(line));
        List<String> missing = new ArrayList<>();
        for (ShareCode.Line line : everything()) {
            ShareCode.Line there = known.get(key(line));
            List<String> choices = new ArrayList<>(there == null ? List.of() : there.choices());
            for (String choice : line.choices()) if (!choices.contains(choice)) choices.add(choice);
            if (there == null || !there.choices().equals(choices)) missing.add((key(line) + " " + String.join(",", choices)).strip());
        }
        assertTrue(missing.isEmpty(), "Add these at the end of share-codes.txt, or if it's there with fewer choices, add those:\n" + String.join("\n", missing));
    }

    private static String key(ShareCode.Line line) {
        return (line.kind() + " " + line.module() + " " + line.setting()).strip();
    }

    private static List<ShareCode.Line> everything() {
        try {
            Bootstrap.init();
        } catch (IllegalAccessError e) {
            // Without the mod loader it stops at the recipes. The blocks, which some mods need, are ready by then.
        }
        // Only there when the mod's own file names an application at Discord, and here there is no such file.
        Set<Module> modules = new LinkedHashSet<>(Modules.all());
        modules.add(PvpMods.DISCORD_STATUS);
        List<ShareCode.Line> lines = new ArrayList<>();
        for (Module module : modules) {
            lines.add(new ShareCode.Line("on", module.id, "", List.of()));
            if (module instanceof HudModule) lines.add(new ShareCode.Line("place", module.id, "", List.of()));
            for (Setting<?> setting : module.settings()) {
                if (setting instanceof Text) continue;
                if (setting instanceof Slider slider) assertEquals(0, slider.step * 100 % 1, 1e-9, "Codes hold hundredths: " + module.id + " " + slider.id);
                List<String> choices = switch (setting) {
                    case Choice<?> choice -> Arrays.stream(choice.options).map(o -> o.name().toLowerCase(Locale.ROOT)).toList();
                    case Picks picks -> picks.options.stream().map(Picks.Option::id).toList();
                    default -> List.of();
                };
                lines.add(new ShareCode.Line(setting.getClass().getSimpleName().toLowerCase(Locale.ROOT), module.id, setting.id, choices));
            }
        }
        return lines;
    }

    private static final String PROFILE = """
            {"fps": {"on": false, "place": {"column": 2, "row": 1, "x": -35.25, "y": 410.5, "scale": 1.25},
              "settings": {"format": "brackets", "own-style": true, "style-background": "#80102030", "style-radius": 12.5}},
             "cps": {"place": {"column": 0, "row": 0, "x": 8.0, "y": 300.0, "scale": 1},
              "settings": {"style-text": {"colour": "#ffffffff", "chroma": true}, "style-radius": 3.0}},
             "zoom": {"on": true, "settings": {"key": -98}}}""";

    private static JsonObject json(String text) {
        return new JsonParser().parse(text).getAsJsonObject();
    }

    @Test
    void whatWasChangedComesBack() {
        String code = ShareCode.write(2, json(PROFILE));
        assertEquals(json("{\"version\": 2, \"modules\": " + PROFILE + "}"), ShareCode.read(code));
        assertTrue(code.matches("GOOSE[0-9A-Za-z]{40,75}"), code);
        assertEquals("GOOSE".length() + 3, ShareCode.write(2, new JsonObject()).length(), "nothing changed");
    }

    /** Codes that players have saved. If this fails, a number was moved or the format changed, and theirs are broken too. */
    @Test
    void aSharedCodeKeepsItsMeaning() {
        String code = "GOOSEBQANycUnvsLQ4vRF3gidisTBEJSurDUDRM4ZzkjWXjT0eGSnBWW2";
        assertEquals(code, ShareCode.write(2, json(PROFILE)));
        assertEquals(json(PROFILE), ShareCode.read(code).get("modules"));
    }

    @Test
    void everyChoiceAndEveryPickComesBack() {
        for (ShareCode.Line line : ShareCode.LINES) {
            for (String choice : line.choices()) {
                String value = line.kind().equals("picks") ? "[\"" + choice + "\",\"" + line.choices().getFirst() + "\"]" : "\"" + choice + "\"";
                JsonObject modules = json("{\"" + line.module() + "\":{\"settings\":{\"" + line.setting() + "\":" + value + "}}}");
                assertEquals(modules, ShareCode.read(ShareCode.write(2, modules)).get("modules"));
            }
        }
    }

    @Test
    void theCodeIsFoundInAMessage() {
        String code = ShareCode.write(2, json(PROFILE));
        assertEquals(json(PROFILE), ShareCode.read("try my setup:\n`" + code + "` it's good").get("modules"));
        for (String none : new String[]{"", "GOOSE", "my goose is loose", "gooseify.site", "GOOSE-" + code.substring(5)}) assertNull(ShareCode.read(none), none);
    }

    @Test
    void aDamagedCodeIsRefused() {
        String code = ShareCode.write(2, json(PROFILE));
        for (int i = 5; i < code.length(); i++) {
            String cut = code.substring(0, i), wrong = cut + (code.charAt(i) == 'x' ? 'y' : 'x') + code.substring(i + 1);
            if (i >= 8) assertThrows(IllegalArgumentException.class, () -> ShareCode.read(cut));
            assertThrows(IllegalArgumentException.class, () -> ShareCode.read(wrong));
        }
    }

    /** Anyone can make a code with a right checksum. It must end in an answer or an exception that importing catches. */
    @Test
    void aMadeUpCodeDoesNoHarm() {
        Random random = new Random(1);
        for (int i = 0; i < 20_000; i++) {
            byte[] bytes = new byte[1 + random.nextInt(60)];
            random.nextBytes(bytes);
            bytes[0] = 2;
            try {
                ShareCode.read(ShareCode.seal(bytes));
            } catch (IllegalArgumentException | BufferUnderflowException e) {
                // Refused.
            }
        }
    }

    /** What this version doesn't know is at the end, so the rest of it still arrives. */
    @Test
    void aNewerCodeGivesWhatIsKnown() {
        JsonObject modules = json("{\"" + ShareCode.LINES.getFirst().module() + "\":{\"on\":true}}");
        byte[] newer = {3, 1, (byte) (ShareCode.LINES.size() << 1 & 0x7F | 0x80), (byte) (ShareCode.LINES.size() >> 6), 9, 9, 9};
        assertEquals(modules, ShareCode.read(ShareCode.seal(newer)).get("modules"));
    }
}
