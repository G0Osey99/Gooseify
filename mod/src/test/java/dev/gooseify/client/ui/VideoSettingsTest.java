package dev.gooseify.client.ui;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.taumc.celeritas.api.options.control.ControlValueFormatter;
import org.taumc.celeritas.api.options.control.CyclingControl;
import org.taumc.celeritas.api.options.control.SliderControl;
import org.taumc.celeritas.api.options.structure.OptionFlag;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VideoSettingsTest {
    /** Argentum doesn't share these, so an update can rename them without the build noticing. */
    @Test
    void theHiddenPartsAreStillThere() throws NoSuchFieldException {
        for (String name : new String[]{"min", "max", "interval"}) assertEquals(int.class, SliderControl.class.getDeclaredField(name).getType());
        assertEquals(ControlValueFormatter.class, SliderControl.class.getDeclaredField("mode").getType());
        assertTrue(CyclingControl.class.getDeclaredField("allowedValues").getType().isArray());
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
}
