package dev.gooseify.client.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MigrationTest {
    private static JsonObject modules(String modules) {
        JsonObject profile = new JsonParser().parse("{\"version\":1,\"modules\":{" + modules + "}}").getAsJsonObject();
        Migration.profile(profile);
        assertEquals(2, profile.get("version").getAsInt());
        return profile.getAsJsonObject("modules");
    }

    private static JsonObject settings(JsonObject modules, String id) {
        return modules.getAsJsonObject(id).getAsJsonObject("settings");
    }

    private static boolean on(JsonObject modules, String id) {
        return modules.getAsJsonObject(id).get("on").getAsBoolean();
    }

    @Test
    void statsInTheListStayAsTheyWere() {
        JsonObject both = modules("\"player-list\":{\"on\":false,\"settings\":{\"size\":80,\"header\":false}},\"tab-stats\":{\"on\":true}");
        assertTrue(on(both, "player-list"));
        assertEquals("stats", settings(both, "player-list").get("look").getAsString());
        // It was switched off, so its size didn't apply.
        assertFalse(settings(both, "player-list").has("size"));
        assertFalse(both.has("tab-stats"));

        JsonObject plain = modules("\"player-list\":{\"on\":true,\"settings\":{\"size\":80}},\"tab-stats\":{\"on\":false}");
        assertTrue(on(plain, "player-list"));
        assertEquals("plain", settings(plain, "player-list").get("look").getAsString());
        assertEquals(80, settings(plain, "player-list").get("size").getAsInt());

        JsonObject neither = modules("\"player-list\":{\"on\":false,\"settings\":{\"size\":80}},\"tab-stats\":{\"on\":false}");
        assertFalse(on(neither, "player-list"));
        assertEquals(80, settings(neither, "player-list").get("size").getAsInt());
    }

    @Test
    void statsOverHeadsMoveToNametags() {
        JsonObject modules = modules("\"nametags\":{\"on\":false,\"settings\":{\"own\":true,\"background\":0}},"
                + "\"nametag-stats\":{\"on\":true,\"settings\":{\"show\":\"level\",\"hubs\":true,\"own\":false}}");
        assertTrue(on(modules, "nametags"));
        JsonObject settings = settings(modules, "nametags");
        assertEquals("level", settings.get("stats").getAsString());
        assertTrue(settings.get("stats-hubs").getAsBoolean());
        assertFalse(settings.has("own"));
        assertFalse(settings.has("background"));

        JsonObject without = modules("\"nametags\":{\"on\":true,\"settings\":{\"own\":true}},\"nametag-stats\":{\"on\":false,\"settings\":{\"show\":\"both\"}}");
        assertTrue(settings(without, "nametags").get("own").getAsBoolean());
        assertEquals("none", settings(without, "nametags").get("stats").getAsString());
    }

    @Test
    void anUntouchedScoreboardFollowsTheOthers() {
        JsonObject settings = settings(modules("\"scoreboard\":{\"on\":true,\"settings\":{\"numbers\":true,\"shadow\":false,\"background\":true,"
                + "\"background-colour\":\"#73101011\",\"title-background\":true,\"title-colour\":\"#59101011\",\"radius\":5.0}}"), "scoreboard");
        assertFalse(settings.has("own-style"));
        assertTrue(settings.get("numbers").getAsBoolean());
    }

    @Test
    void aRestyledScoreboardKeepsItsLook() {
        JsonObject settings = settings(modules("\"scoreboard\":{\"on\":true,\"settings\":{\"shadow\":false,\"background\":false,"
                + "\"background-colour\":\"#73101011\",\"radius\":5.0}}"), "scoreboard");
        assertTrue(settings.get("own-style").getAsBoolean());
        assertFalse(settings.get("style-panel").getAsBoolean());
        // A style of its own starts from today's defaults, so what was left alone is written down too.
        assertEquals("#73101011", settings.get("style-background").getAsString());
        assertFalse(settings.get("style-shadow").getAsBoolean());
        assertEquals(5, settings.get("style-radius").getAsInt());

        JsonObject shadowed = settings(modules("\"scoreboard\":{\"settings\":{\"shadow\":true}}"), "scoreboard");
        assertTrue(shadowed.get("own-style").getAsBoolean());
        assertTrue(shadowed.get("style-shadow").getAsBoolean());
    }

    @Test
    void aNewProfileIsLeftAlone() {
        String text = "{\"version\":2,\"modules\":{\"scoreboard\":{\"settings\":{\"radius\":9}},\"player-list\":{\"on\":false}}}";
        JsonObject profile = new JsonParser().parse(text).getAsJsonObject();
        Migration.profile(profile);
        assertEquals(text, profile.toString());
    }

    @Test
    void partsAndNonsenseAreNoTrouble() {
        assertTrue(modules("").entrySet().isEmpty());
        modules("\"player-list\":5,\"scoreboard\":{\"settings\":[]},\"tab-stats\":{}");
    }
}
