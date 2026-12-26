package dev.gooseify.core.stats;

import static org.junit.jupiter.api.Assertions.*;

import dev.gooseify.core.TestKit;
import dev.gooseify.core.TestKit.FakeClock;
import dev.gooseify.core.TestKit.FakeHttp;
import dev.gooseify.core.TestKit.FakeSettings;
import dev.gooseify.core.TestKit.ManualExecutor;
import dev.gooseify.core.net.Http;
import dev.gooseify.core.util.Store;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HypixelTest {
    @TempDir Path folder;
    private final FakeClock clock = new FakeClock();
    private final FakeHttp http = new FakeHttp();
    private final FakeSettings settings = new FakeSettings();

    HypixelTest() {
        http.answer = TestKit::api;
    }

    private Hypixel make(Executor executor) {
        return new Hypixel(clock, http, new Store(folder), settings, executor);
    }

    private Hypixel make() { return make(Runnable::run); }

    private static PlayerStats.State state(Hypixel h, String name) { return h.get(name).state(); }

    private void run(Hypixel h, long ms) {
        for (long t = 0; t < ms; t += 100) {
            clock.advance(100);
            h.tick();
        }
    }

    private static List<Hypixel.Seen> lobby(String... names) {
        return java.util.Arrays.stream(names).map(n -> new Hypixel.Seen(n, "")).toList();
    }

    @Test
    void looksUpOnceAndKeepsItOnDisk() {
        var h = make();
        assertFalse(h.get("Ace").requested());
        h.request("Ace", Hypixel.Priority.LOBBY);
        var s = h.get("ace");
        assertEquals(PlayerStats.State.OK, s.state());
        assertEquals(10, s.overall().finals());
        assertEquals(TestKit.uuid("Ace"), s.uuid());
        h.request("Ace", Hypixel.Priority.LOBBY);
        assertEquals(1, http.count("/v2/player"));
        assertEquals(Health.Level.WORKING, h.health().level());
        h.close();
        var again = make();
        assertEquals(PlayerStats.State.OK, state(again, "Ace"));
        again.request("Ace", Hypixel.Priority.LOBBY);
        assertEquals(1, http.count("/v2/player"));
        clock.advance(2 * 3600_000 + 1000);
        again.request("Ace", Hypixel.Priority.LOBBY);
        assertEquals(2, http.count("/v2/player"));
    }

    @Test
    void keyNeverReachesTheDisk() throws IOException {
        settings.set(b -> b.hypixelKey("SECRETKEY"));
        http.answer = r -> r.url().contains("mojang") ? TestKit.api(r) : Http.Response.of(200, TestKit.player("Ace"));
        var h = make();
        h.request("Ace", Hypixel.Priority.LOBBY);
        h.close();
        try (var files = Files.walk(folder)) {
            for (var f : files.filter(Files::isRegularFile).toList()) assertFalse(Files.readString(f).contains("SECRETKEY"));
        }
        assertFalse(settings.get().toString().contains("SECRETKEY"));
        assertFalse(http.requests.toString().contains("SECRETKEY"));
    }

    @Test
    void noKeyThenAKey() {
        settings.set(b -> b.hypixelKey(""));
        var h = make();
        h.request("Ace", Hypixel.Priority.LOBBY);
        assertEquals(PlayerStats.State.NO_KEY, state(h, "Ace"));
        assertTrue(h.keyMissing());
        assertEquals(0, http.requests.size());
        settings.set(b -> b.hypixelKey("good"));
        h.request("Ace", Hypixel.Priority.LOBBY);
        assertEquals(PlayerStats.State.OK, state(h, "Ace"));
    }

    @Test
    void refusedKeyPauses() {
        settings.set(b -> b.hypixelKey("bad"));
        var h = make();
        h.request("Ace", Hypixel.Priority.LOBBY);
        assertEquals(PlayerStats.State.NO_KEY, state(h, "Ace"));
        assertTrue(h.keyRefused());
        h.request("Bea", Hypixel.Priority.LOBBY);
        assertEquals(1, http.count("/v2/player"));
        settings.set(b -> b.hypixelKey("good"));
        h.request("Ace", Hypixel.Priority.LOBBY);
        assertEquals(PlayerStats.State.OK, state(h, "Ace"));
        assertFalse(h.keyRefused());
    }

    @Test
    void outagesAreRetriedWithBackoff() {
        http.answer = r -> r.url().contains("mojang") ? TestKit.api(r) : Http.Response.of(503, "");
        var h = make();
        h.request("Ace", Hypixel.Priority.LOBBY);
        assertEquals(PlayerStats.State.PENDING, state(h, "Ace")); // quiet at first
        assertEquals("Hypixel is down", h.get("Ace").error());
        clock.advance(1000);
        h.request("Ace", Hypixel.Priority.LOBBY);
        assertEquals(1, http.count("/v2/player"));
        clock.advance(1000);
        h.request("Ace", Hypixel.Priority.LOBBY);
        assertEquals(2, http.count("/v2/player"));
        clock.advance(4000);
        h.request("Ace", Hypixel.Priority.LOBBY);
        assertEquals(PlayerStats.State.ERROR, state(h, "Ace"));
        http.answer = TestKit::api;
        h.retry("Ace");
        assertEquals(PlayerStats.State.OK, state(h, "Ace"));
    }

    @Test
    void waitsWhenNoRequestsAreLeft() {
        http.answer = r -> {
            var reply = TestKit.api(r);
            if (r.url().contains("mojang")) return reply;
            return new Http.Response(200, reply.body(), java.util.Map.of("RateLimit-Remaining", "0", "RateLimit-Reset", "100"), "");
        };
        var h = make();
        h.request("Ace", Hypixel.Priority.LOBBY);
        h.request("Bea", Hypixel.Priority.LOBBY);
        assertEquals(1, http.count("/v2/player"));
        run(h, 101_000);
        assertEquals(2, http.count("/v2/player"));
    }

    @Test
    void nicks() {
        var h = make();
        String madeUp = "aaaaaaaaaaaa1aaaaaaaaaaaaaaaaaaa";
        h.setLobby(List.of(new Hypixel.Seen("Real", TestKit.uuid("Real")), new Hypixel.Seen("Fake", madeUp)));
        assertEquals(PlayerStats.State.OK, state(h, "Real"));
        assertEquals(PlayerStats.State.NICKED, state(h, "Fake"));
        assertEquals(0, http.count("mojang"));
        // An account's UUID under a name that isn't theirs is a nick, and whose it is isn't kept.
        h.setLobby(List.of(new Hypixel.Seen("Borrowed", TestKit.uuid("Hidden"))));
        assertEquals(PlayerStats.State.NICKED, state(h, "Borrowed"));
        assertEquals("", h.get("Borrowed").uuid());
        // No account at Mojang.
        http.answer = r -> r.url().contains("mojang") ? Http.Response.of(404, "") : TestKit.api(r);
        h.request("Nobody", Hypixel.Priority.LOBBY);
        assertEquals(PlayerStats.State.NICKED, state(h, "Nobody"));
    }

    @Test
    void youAreNeverANick() {
        String madeUp = "aaaaaaaaaaaa1aaaaaaaaaaaaaaaaaaa", dashed = TestKit.uuid("You").replaceFirst("(.{8})(.{4})(.{4})(.{4})(.{12})", "$1-$2-$3-$4-$5");
        http.answer = r -> r.url().contains("mojang") ? Http.Response.of(404, "") : TestKit.api(r);
        // Before the client says who you are, it's a name like any other, and that's kept on disk.
        var before = make();
        before.setLobby(List.of(new Hypixel.Seen("Real", TestKit.uuid("Real")), new Hypixel.Seen("You", madeUp)));
        assertEquals(PlayerStats.State.NICKED, state(before, "You"));
        before.close();

        var h = make();
        h.setAccount("You", dashed);
        h.request("you", Hypixel.Priority.CHAT);
        assertEquals(PlayerStats.State.OK, state(h, "You"));
        assertEquals(TestKit.uuid("You"), h.get("You").uuid());
        h.setLobby(List.of(new Hypixel.Seen("Real", TestKit.uuid("Real")), new Hypixel.Seen("You", madeUp)));
        assertEquals(PlayerStats.State.OK, state(h, "You"));
        assertEquals(PlayerStats.State.OK, h.lookupNow("You").stats().state());
        // Under a nick, the list has your account with another name.
        h.setLobby(List.of(new Hypixel.Seen("Disguise", TestKit.uuid("You"))));
        assertEquals(PlayerStats.State.NICKED, state(h, "Disguise"));
        // Someone else's name, once another account plays.
        h.setAccount("Other", TestKit.uuid("Other"));
        h.retry("You");
        assertEquals(PlayerStats.State.NICKED, state(h, "You"));
    }

    @Test
    void knownByNameThenSeenAsSomeoneElse() {
        var h = make();
        h.request("Twin", Hypixel.Priority.CHAT);
        assertEquals(PlayerStats.State.OK, state(h, "Twin"));
        h.setLobby(List.of(new Hypixel.Seen("Real", TestKit.uuid("Real")),
                new Hypixel.Seen("Twin", "aaaaaaaaaaaa1aaaaaaaaaaaaaaaaaaa")));
        assertEquals(PlayerStats.State.NICKED, state(h, "Twin"));
    }

    @Test
    void lobbyBeforeChatAndSixAtOnce() {
        var work = new ManualExecutor();
        var h = make(work);
        work.runAll();
        h.request("Chat1", Hypixel.Priority.CHAT);
        h.request("Chat2", Hypixel.Priority.CHAT);
        assertEquals(1, work.waiting.size()); // one chat lookup at a time
        h.setLobby(lobby("L1", "L2", "L3", "L4", "L5", "L6", "L7"));
        assertEquals(6, work.waiting.size());
        work.runAll();
        var mojang = http.requests.stream().filter(r -> r.url().contains("mojang")).map(Http.Request::url).toList();
        assertTrue(mojang.indexOf(mojangUrl("L7")) < mojang.size());
        run(h, 500);
        work.runAll();
        for (String n : List.of("Chat1", "Chat2", "L1", "L7")) assertEquals(PlayerStats.State.OK, state(h, n), n);
    }

    private static String mojangUrl(String name) { return "https://api.mojang.com/users/profiles/minecraft/" + name; }

    @Test
    void leavingTheLobbyDropsWhoWasWaiting() {
        var work = new ManualExecutor();
        var h = make(work);
        work.runAll();
        h.setLobby(lobby("A", "B", "C", "D", "E", "F", "Gone"));
        h.leaveLobby();
        work.runAll();
        assertEquals(0, http.count(mojangUrl("Gone")));
        h.request("Gone", Hypixel.Priority.LOBBY);
        work.runAll();
        assertEquals(PlayerStats.State.OK, state(h, "Gone"));
    }

    private Http.Response tagged(Http.Request r) {
        if (!r.url().contains("urchin")) return TestKit.api(r);
        var ids = dev.gooseify.core.util.Json.items(dev.gooseify.core.util.Json.get(dev.gooseify.core.util.Json.parse(r.body()), "uuids"));
        var players = new com.google.gson.JsonObject();
        ids.forEach(id -> players.add(id.getAsString(), dev.gooseify.core.util.Json.parse("[{\"tag_type\":\"sniper\"}]")));
        return Http.Response.of(200, dev.gooseify.core.util.Json.write(dev.gooseify.core.util.Json.object("players", players)));
    }

    @Test
    void tagServiceAsksTheLobbyInOneBatch() {
        settings.set(b -> b.urchinKey("u"));
        http.answer = this::tagged;
        var h = make();
        h.setLobby(lobby("A", "B", "C"));
        run(h, 5000);
        for (String n : List.of("A", "B", "C")) {
            assertEquals("S", h.get(n).tags().get(0).shortText(), n);
            assertEquals(0, h.get(n).tagState().pending());
        }
        assertTrue(http.count("urchin.gg/v3/players") <= 2);
        var urchin = h.serviceStatus().get(0);
        assertEquals("Urchin", urchin.name());
        assertEquals(Health.Level.WORKING, urchin.health().level());
    }

    @Test
    void servicesWithoutKeysAreOff() {
        var h = make();
        h.setLobby(lobby("A"));
        run(h, 2000);
        assertEquals(0, http.count("urchin") + http.count("xadia") + http.count("watcher") + http.count("bordic"));
        assertTrue(h.serviceStatus().stream().noneMatch(TagServices.Status::on));
    }

    @Test
    void refusedTagKeyIsSaidForEveryoneAndTheNextOneIsTried() {
        settings.set(b -> b.urchinKey("u"));
        http.answer = r -> r.url().contains("urchin") ? Http.Response.of(403, "") : TestKit.api(r);
        var h = make();
        h.setLobby(lobby("A"));
        run(h, 2000);
        h.request("B", Hypixel.Priority.LOBBY);
        for (String n : List.of("A", "B")) {
            assertNotEquals(0, h.get(n).tagState().failed(), n);
            assertEquals(0, h.get(n).tagState().pending(), n);
        }
        assertEquals(1, http.count("urchin.gg/v3/players"));
        assertEquals(Health.Level.REFUSED, h.serviceStatus().get(0).health().level());
        http.answer = this::tagged;
        settings.set(b -> b.urchinKey("another"));
        run(h, 100); // the game asks again every second
        h.setLobby(lobby("A", "B"));
        run(h, 5000);
        assertEquals(1, h.get("A").tags().size());
        assertEquals(0, h.get("B").tagState().failed());
        settings.set(b -> b.urchinKey(""));
        run(h, 100);
        assertTrue(h.get("A").tags().isEmpty()); // turned off: its data goes
    }

    @Test
    void aNewKeyLeavesWhatIsKnownOfTheOthers() {
        settings.set(b -> b.urchinKey("u"));
        http.answer = r -> r.url().contains("xadia") ? Http.Response.of(403, "") : tagged(r);
        var h = make();
        h.setLobby(lobby("A"));
        run(h, 5000);
        settings.set(b -> b.xadiaKey("x"));
        run(h, 100); // the game asks again every second
        h.setLobby(lobby("A"));
        run(h, 5000);
        assertEquals(Health.Level.WORKING, h.health().level());
        assertEquals(Health.Level.WORKING, h.serviceStatus().get(0).health().level());
        assertEquals(Health.Level.REFUSED, h.serviceStatus().get(1).health().level());
        settings.set(b -> b.watcherKey("w"));
        run(h, 100);
        assertEquals(Health.Level.WORKING, h.health().level());
        assertEquals(Health.Level.WORKING, h.serviceStatus().get(0).health().level());
        assertEquals(Health.Level.REFUSED, h.serviceStatus().get(1).health().level());
    }

    @Test
    void oneRefusedInABatchDoesNotCostTheOthers() {
        settings.set(b -> b.urchinKey("u"));
        http.answer = r -> r.url().contains("urchin") && r.body().contains(TestKit.uuid("Bad").substring(0, 8))
                ? Http.Response.of(400, "") : tagged(r);
        var h = make();
        h.setLobby(lobby("Bad", "Good"));
        run(h, 10_000);
        assertEquals(1, h.get("Good").tags().size());
        assertNotEquals(0, h.get("Bad").tagState().failed());
    }

    @Test
    void theLastRequestsAreKeptForTheLobby() {
        http.answer = r -> {
            var reply = TestKit.api(r);
            if (r.url().contains("mojang")) return reply;
            return new Http.Response(200, reply.body(), java.util.Map.of("RateLimit-Remaining", "50", "RateLimit-Reset", "100"), "");
        };
        var h = make();
        h.request("Spender", Hypixel.Priority.LOBBY);
        h.request("Hubber", Hypixel.Priority.CHAT);
        h.request("Mine", Hypixel.Priority.LOBBY);
        assertEquals(PlayerStats.State.OK, state(h, "Mine"));
        assertEquals(2, http.count("/v2/player"));
    }
}
