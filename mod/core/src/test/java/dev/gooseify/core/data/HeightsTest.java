package dev.gooseify.core.data;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.gooseify.core.stats.Duels;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.Playing;
import dev.gooseify.core.util.Store;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HeightsTest {
    @TempDir
    Path folder;

    private Heights heights() { return new Heights(new Store(folder), Runnable::run); }

    @Test
    void knowsTheListedMaps() {
        assertEquals(111, heights().limit("Lighthouse"));
        assertEquals(0, heights().limit(""));
        assertEquals(0, heights().limit("Nowhere At All"));
    }

    @Test
    void goesByTheGame() {
        Playing bedwars = new Playing(GameMode.BEDWARS, 0, 0), bridge = new Playing(GameMode.DUELS, Duels.typeFrom("Bridge Doubles"), 0);
        assertEquals(111, heights().limit(bedwars, "Lighthouse"));
        assertEquals(100, heights().limit(bridge, "Lighthouse"));
        assertEquals(111, heights().limit(new Playing(GameMode.DUELS, Duels.typeFrom("Bed Wars Duel"), 0), "Lighthouse"));
        assertEquals(0, heights().limit(new Playing(GameMode.DUELS, Duels.typeFrom("Sumo Duel"), 0), "Lighthouse"));
        assertEquals(0, heights().limit(new Playing(GameMode.SKYWARS, 0, 0), "Lighthouse"));
        heights().refused(bridge, "Aquatica", 99);
        assertEquals(99, heights().limit(bridge, "aquatica"));
        assertEquals(100, heights().limit(bridge, "Hyperfrost"));
        assertEquals(103, heights().limit(bridge, "Bashe"));
        assertEquals(100, heights().limit(bridge, ""));
    }

    @Test
    void learnsFromRefusalsAndKeepsThem() {
        Heights first = heights();
        first.refused("Nowhere At All", 120);
        first.refused("Lighthouse", 109);
        first.refused("Acropolis", 140); // too far off to be the limit
        first.refused("", 90);
        Heights later = heights();
        assertEquals(120, later.limit("nowhere at all"));
        assertEquals(109, later.limit("Lighthouse"));
        assertEquals(101, later.limit("Acropolis"));
    }

    @Test
    void onlyABlockThatStayedRaisesTheLimit() {
        Playing bridge = new Playing(GameMode.DUELS, Duels.typeFrom("Bridge Doubles"), 0);
        Heights heights = heights();
        heights.refused(bridge, "", 104); // against a tall part of the map
        heights.built(bridge, "", 99);
        assertEquals(100, heights.limit(bridge, ""));
        heights.built(bridge, "", 101);
        assertEquals(102, heights.limit(bridge, ""));
        heights.built(bridge, "", 140); // too far off to be the limit
        assertEquals(102, heights().limit(bridge, ""));
        heights.built("Nowhere At All", 90); // it says nothing about where the limit is
        assertEquals(0, heights.limit("Nowhere At All"));
    }

    @Test
    void survivesAFileThatMakesNoSense() throws Exception {
        Files.writeString(folder.resolve("heights.json"), "{\"lighthouse\": \"x\", \"glacier\": 9999, \"nowhere\": 88}");
        assertEquals(111, heights().limit("Lighthouse"));
        assertEquals(106, heights().limit("Glacier"));
        assertEquals(88, heights().limit("Nowhere"));
        Files.writeString(folder.resolve("heights.json"), "[1");
        assertEquals(111, heights().limit("Lighthouse"));
    }
}
