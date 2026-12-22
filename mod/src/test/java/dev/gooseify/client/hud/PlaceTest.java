package dev.gooseify.client.hud;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlaceTest {
    @Test
    void keepsItsCornerWhenTheWindowGrows() {
        Place place = new Place(0, 0, 8, 8);
        place.moveTo(1150, 680, 100, 20, 1280, 720);
        assertEquals(2, place.column);
        assertEquals(2, place.row);
        assertEquals(1920 - 130, place.left(100, 1920), 0.01);
        assertEquals(1080 - 40, place.top(20, 1080), 0.01);
    }

    @Test
    void staysPutWhenMovedAnywhere() {
        for (float x = 0; x <= 1180; x += 59) {
            for (float y = 0; y <= 700; y += 35) {
                Place place = new Place(0, 0, 0, 0);
                place.moveTo(x, y, 100, 20, 1280, 720);
                assertEquals(x, place.left(100, 1280), 0.01);
                assertEquals(y, place.top(20, 720), 0.01);
            }
        }
    }

    @Test
    void neverLeavesTheScreen() {
        Place place = new Place(0, 0, 0, 0);
        place.moveTo(5000, -300, 100, 20, 1280, 720);
        assertEquals(1180, place.left(100, 1280), 0.01);
        assertEquals(0, place.top(20, 720), 0.01);
        assertEquals(0, new Place(0, 0, 900, 0).left(100, 50), 0.01, "wider than the screen sits at its left");
    }

    @Test
    void middleStaysCentredWhenItsSizeChanges() {
        Place place = new Place(1, 0, 0, 0);
        assertEquals(590, place.left(100, 1280), 0.01);
        assertEquals(540, place.left(200, 1280), 0.01);
    }

    @Test
    void savesAndLoads() {
        Place place = new Place(1, 2, 12.5f, 40);
        place.scale = 1.35f;
        Place other = new Place(0, 0, 0, 0);
        other.load(place.save());
        assertEquals(place.save(), other.save());
    }

    @Test
    void badSavedNumbersAreBroughtInRange() {
        JsonObject json = new Place(0, 0, 0, 0).save();
        json.addProperty("column", 9);
        json.addProperty("scale", 400);
        Place place = new Place(0, 0, 0, 0);
        place.load(json);
        assertEquals(2, place.column);
        assertEquals(Place.MAX_SCALE, place.scale);
    }
}
