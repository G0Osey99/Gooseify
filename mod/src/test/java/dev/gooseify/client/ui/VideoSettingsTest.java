package dev.gooseify.client.ui;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.taumc.celeritas.api.options.binding.OptionBinding;
import org.taumc.celeritas.api.options.control.ControlValueFormatter;
import org.taumc.celeritas.api.options.control.CyclingControl;
import org.taumc.celeritas.api.options.control.SliderControl;
import org.taumc.celeritas.api.options.structure.OptionFlag;
import org.taumc.celeritas.api.options.structure.OptionImpl;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VideoSettingsTest {
    /** Argentum doesn't share these, so an update can rename them without the build noticing. */
    @Test
    void theHiddenPartsAreStillThere() throws NoSuchFieldException {
        for (String name : new String[]{"min", "max", "interval"}) assertEquals(int.class, SliderControl.class.getDeclaredField(name).getType());
        assertEquals(ControlValueFormatter.class, SliderControl.class.getDeclaredField("mode").getType());
        assertTrue(CyclingControl.class.getDeclaredField("allowedValues").getType().isArray());
        assertEquals(OptionBinding.class, OptionImpl.class.getDeclaredField("binding").getType());
    }

    /** "Back to default" is what a new install has, so another first setting there needs another line in VideoSettings.STARTS. */
    @Test
    void weKnowWhatTheLauncherSetsFirst() throws IOException {
        Map<String, String> seeds = new HashMap<>();
        for (var seed : new JsonParser().parse(Files.readString(Path.of("../channel/client.json"))).getAsJsonObject().getAsJsonArray("seeds")) {
            var each = seed.getAsJsonObject();
            seeds.put(each.get("path").getAsString(), each.get("text").getAsString().replaceAll("\\s+", " ").strip());
        }
        assertEquals(Map.of("options.txt", "maxFps:260 enableVsync:false", "config/cera.json", "{ \"optifine_cosmetics\": false }"), seeds);
        assertEquals(List.of(Integer.MAX_VALUE, 0, 0), Stream.of("minecraft.max_frame_rate", "minecraft.vsync", "cera.optifine_cosmetics").map(VideoSettings.STARTS::get).toList());
    }

    @Test
    void everyDefaultIsOfASettingWeHave() {
        Set<String> ids = new HashSet<>();
        for (VideoLayout.Page page : VideoLayout.load()) for (VideoLayout.Group group : page.groups()) group.lines().forEach(line -> ids.add(line.id()));
        for (String id : VideoSettings.STARTS.keySet()) assertTrue(ids.contains(id), id);
        // Brightness and the like are Minecraft's own, which can't be asked while it runs.
        for (String id : ids) if (id.startsWith("minecraft.") && !id.equals("minecraft.biome_blend")) assertTrue(VideoSettings.STARTS.containsKey(id), id);
    }

    /** Otherwise the build checks our video settings against other mods than players get. */
    @Test
    void weBuildAgainstTheModsPlayersGet() throws IOException {
        Properties ours = new Properties();
        try (var in = Files.newBufferedReader(Path.of("gradle.properties"))) {
            ours.load(in);
        }
        int found = 0;
        for (var mod : new JsonParser().parse(Files.readString(Path.of("../channel/client.json"))).getAsJsonObject().getAsJsonArray("mods")) {
            var each = mod.getAsJsonObject();
            String id = each.get("id").getAsString();
            if (!id.equals("argentum") && !id.equals("cera")) continue;
            assertEquals(each.get("version").getAsString(), ours.getProperty(id + "_version"));
            found++;
        }
        assertEquals(2, found);
    }

    /** A new one would need its own line in VideoSettings.settle. */
    @Test
    void nothingElseHasToHappenAfterAChange() {
        assertEquals(List.of("REQUIRES_RENDERER_RELOAD", "REQUIRES_RENDERER_UPDATE", "REQUIRES_ASSET_RELOAD", "REQUIRES_GAME_RESTART", "REQUIRES_SHADER_PIPELINE_RELOAD"),
                Arrays.stream(OptionFlag.values()).map(Enum::name).toList());
    }

    @Test
    void everySettingHasOnePlace() {
        List<VideoLayout.Page> pages = VideoLayout.load();
        Set<String> ids = new HashSet<>(), places = new HashSet<>();
        for (VideoLayout.Page page : pages) {
            assertFalse(page.title().isEmpty());
            for (String id : page.also()) assertTrue(places.add(id), id);
            for (VideoLayout.Group group : page.groups()) {
                assertFalse(group.lines().isEmpty(), group.title());
                for (VideoLayout.Line line : group.lines()) {
                    assertTrue(line.id().matches("[a-z-]+\\.[a-z0-9_]+"), line.id());
                    assertTrue(ids.add(line.id()), line.id());
                    // Sentences without a full stop, like all our words, and short enough for one line.
                    for (String words : List.of(line.name(), line.about())) {
                        assertTrue(words.isEmpty() || !Character.isLowerCase(words.charAt(0)) && !words.endsWith("."), line.toString());
                        assertTrue(words.length() <= 72, line.toString());
                    }
                    // Beside another one there's no room for it.
                    if (group.pairs()) assertEquals("", line.about(), line.id());
                }
            }
        }
        assertEquals("general", pages.getFirst().id());
        assertTrue(places.contains(VideoPage.SHADERS));
        assertTrue(ids.size() > 100, "Only " + ids.size());
    }

    @Test
    void readsPagesGroupsAndSettings() {
        VideoLayout.Page page = VideoLayout.parse(List.of("# A note", "", "== sky environment | Sky | A hint", "++ Clouds", "cera.stars | Stars | | night", "cera.sun")).getFirst();
        assertEquals("sky", page.id());
        assertEquals(List.of("sky", "environment"), page.also());
        assertEquals("A hint", page.note());
        VideoLayout.Group group = page.groups().getFirst();
        assertTrue(group.pairs());
        assertEquals(List.of(new VideoLayout.Line("cera.stars", "Stars", "", "night"), new VideoLayout.Line("cera.sun", "", "", "")), group.lines());
        assertThrows(IllegalArgumentException.class, () -> VideoLayout.parse(List.of("== a | A", "-- B", "c.d | 1 | 2 | 3 | 4")));
    }

    @Test
    void aSearchNeedsEveryWord() {
        assertTrue(Card.matching("Fog  shape", "The shape of the fog"));
        assertFalse(Card.matching("fog colour", "The shape of the fog"));
    }
}
