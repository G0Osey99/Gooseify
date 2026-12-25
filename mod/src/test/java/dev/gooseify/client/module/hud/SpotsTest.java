package dev.gooseify.client.module.hud;

import dev.gooseify.client.hud.Place;
import org.junit.jupiter.api.Test;

import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Nothing starts out on top of anything else at 1280x720, with everything on and as big as it normally gets. */
class SpotsTest {
    private static final float W = 1280, H = 720;

    private record Box(String name, Rectangle2D.Float area) {
    }

    private final List<Box> huds = new ArrayList<>();

    private void hud(String name, Place place, float width, float height) {
        huds.add(new Box(name, new Rectangle2D.Float(place.left(width, W), place.top(height, H), width, height)));
    }

    private static Box fixed(String name, float x, float y, float width, float height) {
        return new Box(name, new Rectangle2D.Float(x, y, width, height));
    }

    SpotsTest() {
        hud("FPS", Spots.fps(), 78, 22);
        hud("CPS", Spots.cps(), 92, 22);
        hud("Ping", Spots.ping(), 60, 22);
        hud("Replays", Spots.replay(), 84, 22);
        // Four effects, as many as a match usually gives.
        hud("Potion effects", Spots.effects(), 200, 4 * 22 + 4);
        hud("Coordinates", Spots.coordinates(), 110, 4 * 18 + 6);
        hud("Boss bar", Spots.bossBar(), 480, 30);
        hud("Direction", Spots.direction(), 240, 24);
        hud("Armour", Spots.armour(), 76, 5 * 22 + 4);
        hud("Item count", Spots.heldCount(), 72, 26);
        hud("Clock", Spots.clock(), 92, 22);
        hud("Session time", Spots.session(), 118, 22);
        hud("Server address", Spots.server(), 150, 22);
        hud("Memory", Spots.memory(), 108, 22);
        hud("Resource pack", Spots.pack(), 220, 28);
        // Fifteen lines under the title, the most there can be.
        hud("Scoreboard", Spots.scoreboard(), 304, (13 + 15 * 9 + 2) * 2);
        hud("Keystrokes", Spots.keystrokes(), 92, 110);
        hud("Combo", Spots.combo(), 84, 22);
        hud("Reach", Spots.reach(), 96, 22);
        hud("Speed", Spots.speed(), 84, 22);
        // Eight players with the columns shown at first; more of either reaches into the game's middle or its chat.
        hud("Player table", Spots.playerTable(), 430, 250);
        hud("Session stats", Spots.sessionStats(), 257, 166);
        hud("Bed Wars game", Spots.game(), 180, 112);
        // Three of them, as many as there can be.
        hud("Teammates", Spots.teammates(), 210, 3 * 18 + 38);
        // Four rows of two long names.
        hud("Kill feed", Spots.killFeed(), 290, 4 * 24);
        hud("Height limit", Spots.heightLimit(), 112, 22);
        hud("Resources", Spots.resources(), 200, 26);
        // Four upgrades and two traps.
        hud("Team upgrades", Spots.upgrades(), 94, 6 * 18 + 6);
    }

    @Test
    void nothingOverlaps() {
        for (int i = 0; i < huds.size(); i++) {
            for (int j = i + 1; j < huds.size(); j++) apart(huds.get(i), huds.get(j));
        }
    }

    @Test
    void theGamesOwnThingsStayClear() {
        for (Box hud : huds) {
            // The hotbar with hearts, armour and food above it, at the largest interface size.
            apart(hud, fixed("the hotbar", W / 2 - 273, H - 150, 546, 150));
            apart(hud, fixed("the crosshair", W / 2 - 60, H / 2 - 60, 120, 120));
            // Chat at the normal interface size, opened to its full height.
            apart(hud, fixed("chat", 0, H - 56 - 360, 652, 360));
        }
    }

    @Test
    void everythingIsOnTheScreen() {
        Rectangle2D screen = new Rectangle2D.Float(0, 0, W, H);
        for (Box hud : huds) assertTrue(screen.contains(hud.area), hud.name + " at " + hud.area);
    }

    private static void apart(Box a, Box b) {
        assertFalse(a.area.intersects(b.area), a.name + " and " + b.name + " overlap: " + a.area + " and " + b.area);
    }
}
