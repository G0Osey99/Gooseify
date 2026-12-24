package dev.gooseify.client.ui;

import com.ventooth.swansong.shader.loader.config.ConfigChoice;
import com.ventooth.swansong.shader.loader.config.ConfigProfile;
import com.ventooth.swansong.shader.preprocessor.Option;
import dev.rdh.cera.modules.shaders.ShaderPacksScreen;
import it.unimi.dsi.fastutil.objects.ObjectList;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShadersTest {
    /** Cera doesn't share these, so an update can rename them without the build noticing. */
    @Test
    void theHiddenPartsAreStillThere() throws NoSuchFieldException {
        assertEquals(Option.class, ConfigChoice.class.getDeclaredField("option").getType());
        assertTrue(List.class.isAssignableFrom(ConfigProfile.class.getDeclaredField("profiles").getType()));
        assertTrue(ObjectList.class.isAssignableFrom(ConfigProfile.class.getDeclaredField("allOptions").getType()));
        for (String name : new String[]{"QUALITIES", "HAND_DEPTHS"}) assertEquals(float[].class, ShaderPacksScreen.class.getDeclaredField(name).getType());
    }

    /** By name, so that nothing of Cera's is loaded for players without it. */
    @Test
    void itsScreenIsStillTheOneWeReplace() {
        assertEquals("dev.rdh.cera.modules.shaders.ShaderPacksScreen", ShaderPacksScreen.class.getName());
    }

    @Test
    void anyNumberInItsFileIsOneOfTheChoices() {
        float[] values = {0.5f, 1, 2};
        assertEquals(1, Shaders.nearest(values, 1));
        assertEquals(0, Shaders.nearest(values, -7));
        assertEquals(2, Shaders.nearest(values, 1.8));
        assertEquals(2, Shaders.nearest(values, 100));
    }

    @Test
    void aTipCutIntoLinesIsTextAgain() {
        assertEquals("", Shaders.sentences(List.of()));
        assertEquals("Softer light. Costs a lot of frames", Shaders.sentences(List.of("- Softer light", "- Costs a lot of", "  frames")));
        assertEquals("Is it on? Yes.", Shaders.sentences(List.of("\u00a7e- Is it on?", "", "- Yes.")));
    }
}
