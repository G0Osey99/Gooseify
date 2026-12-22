package dev.gooseify.core.data;

import static org.junit.jupiter.api.Assertions.*;

import dev.gooseify.core.TestKit;
import dev.gooseify.core.TestKit.FakeClock;
import dev.gooseify.core.TestKit.FakeHttp;
import dev.gooseify.core.TestKit.FakeSettings;
import dev.gooseify.core.net.Http;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.Hypixel;
import dev.gooseify.core.util.Store;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SessionTest {
    @TempDir Path folder;
    private final FakeClock clock = new FakeClock();
    private final FakeHttp http = new FakeHttp();
    private final FakeSettings settings = new FakeSettings();
    private int finals = 100, deaths = 40, wins = 20;

    SessionTest() {
        http.answer = r -> {
            if (!r.url().contains("/v2/player")) return TestKit.api(r);
            if (!"good".equals(r.headers().get("API-Key"))) return Http.Response.of(403, "");
            String name = TestKit.name(r.url().substring(r.url().indexOf('=') + 1));
            return Http.Response.of(200, "{\"success\":true,\"player\":{\"displayname\":\"" + name
                    + "\",\"stats\":{\"Bedwars\":{\"final_kills_bedwars\":" + finals + ",\"final_deaths_bedwars\":" + deaths
                    + ",\"wins_bedwars\":" + wins + "}}}}");
        };
    }

    private void api(int f, int d, int w) {
        finals = f;
        deaths = d;
        wins = w;
    }

    private Session make(String self) {
        var store = new Store(folder);
        var hypixel = new Hypixel(clock, http, store, settings, Runnable::run);
        var session = new Session(clock, Runnable::run, hypixel, new SessionFile(clock, store), quests -> {});
        session.setSelf(self);
        session.enable(true);
        session.tick();
        return session;
    }

    private void refetch(Session s) {
        clock.advance(91_000);
        s.tick();
    }

    @Test
    void offAsksNothingAndNoKeySaysSo() {
        var store = new Store(folder);
        var hypixel = new Hypixel(clock, http, store, settings, Runnable::run);
        var s = new Session(clock, Runnable::run, hypixel, new SessionFile(clock, store), quests -> {});
        s.setSelf("Goose");
        s.tick();
        assertTrue(http.requests.isEmpty());
        settings.set(b -> b.hypixelKey(""));
        s.enable(true);
        s.tick();
        assertTrue(s.view().status().contains("add your Hypixel API key"));
        settings.set(b -> b.hypixelKey("good"));
        s.tick();
        assertTrue(s.view().ready());
    }

    @Test
    void countsSinceItStarted() {
        var s = make("Goose");
        assertEquals(0, s.view().delta().overall().finals());
        s.gameStarted();
        s.startClock(GameMode.BEDWARS);
        s.count(LiveCounts.Event.FINAL);
        s.count(LiveCounts.Event.FINAL);
        assertEquals(2, s.view().delta().overall().finals());
        clock.advance(3000);
        s.stopClock();
        assertEquals(1, s.view().time().get(0).games());
        assertTrue(s.view().time().get(0).average() >= 2);
        s.leftServer();
        api(102, 41, 21);
        refetch(s);
        var d = s.view().delta().overall();
        assertEquals(2, d.finals());
        assertEquals(1, d.finalDeaths());
        assertEquals(1, d.wins());
        s.doesNotCount();
        s.count(LiveCounts.Event.FINAL);
        assertEquals(2, s.view().delta().overall().finals());
        s.leftServer();
        s.enable(false);
        s.enable(true);
        assertEquals(2, s.view().delta().overall().finals());

        var resumed = make("Goose");
        assertEquals(2, resumed.view().delta().overall().finals());
        assertEquals(1, resumed.view().time().get(0).games());
        resumed.reset();
        assertEquals(0, resumed.view().delta().overall().finals());
    }

    @Test
    void eachAccountHasItsOwnAndABusyFileIsKept() throws Exception {
        var s = make("Goose");
        api(102, 40, 20);
        refetch(s);
        s.setSelf("Alt");
        refetch(s);
        assertEquals(0, s.view().delta().overall().finals());
        assertEquals("Alt", s.view().overall().name());
        Path file = folder.resolve("session.json"), kept = folder.resolve("session.kept");
        assertTrue(Files.readString(file).contains("\"Alt\""));
        Files.move(file, kept);
        Files.createDirectories(file);
        s.reset();
        assertTrue(Files.isDirectory(file));
        Files.delete(file);
        Files.move(kept, file);
        refetch(s);
        assertTrue(Files.readString(file).contains("\"Goose\"") && Files.readString(file).contains("\"Alt\""));
        api(110, 41, 21);
        assertEquals(10, make("Goose").view().delta().overall().finals());
    }
}
