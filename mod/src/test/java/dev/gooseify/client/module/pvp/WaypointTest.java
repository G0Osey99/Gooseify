package dev.gooseify.client.module.pvp;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WaypointTest {
    @Test
    void comesBackFromTheFile() {
        Waypoint base = new Waypoint("Base", -120, 64, 3000, 0xFF6CB4FF);
        base.shown = false;
        var file = Waypoint.write(Map.of("server example.org / 0", List.of(base), "world Empty / 0", List.of()));
        var read = Waypoint.read(new JsonParser().parse(file.toString()).getAsJsonObject());
        assertEquals(1, read.size());
        Waypoint back = read.get("server example.org / 0").getFirst();
        assertEquals("Base -120 64 3000", back.name + " " + back.x + " " + back.y + " " + back.z);
        assertEquals(0xFF6CB4FF, back.colour);
        assertFalse(back.shown);
    }

    @Test
    void aBadEntryCostsOnlyItself() {
        var read = Waypoint.read(new JsonParser().parse("""
                {"a": [{"name": "No place"}, 7, {"name": "Good", "x": 1, "y": 999, "z": 3, "colour": "#F5943B"}], "b": 4, "c": [{}]}""").getAsJsonObject());
        assertEquals(1, read.size());
        assertEquals("Good", read.get("a").getFirst().name);
        assertEquals(255, read.get("a").getFirst().y);
        assertTrue(read.get("a").getFirst().shown);
        assertTrue(Waypoint.read(null).isEmpty());
    }

    /** Looking along -z, as OpenGL does without a camera, with a lens of 90 degrees both ways. */
    @Test
    void findsAPlaceOnTheScreen() {
        Projection projection = new Projection();
        for (int i = 0; i < 16; i += 5) projection.view[i] = 1;
        projection.lens[0] = projection.lens[5] = 1;
        projection.lens[10] = -1;
        projection.lens[11] = -1;
        projection.lens[14] = -0.1f;
        assertTrue(projection.find(0, 0, -10));
        assertEquals(0.5f, projection.x, 1e-5);
        assertEquals(0.5f, projection.y, 1e-5);
        assertTrue(projection.find(10, 5, -10));
        assertEquals(1, projection.x, 1e-5);
        assertEquals(0.25f, projection.y, 1e-5);
        assertFalse(projection.find(0, 0, 10));
    }
}
