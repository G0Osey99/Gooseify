package dev.gooseify.core.game;

import dev.gooseify.core.Effect;
import dev.gooseify.core.TestKit;
import dev.gooseify.core.TestKit.FakeClock;
import dev.gooseify.core.TestKit.FakeHttp;
import dev.gooseify.core.TestKit.FakeSettings;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.util.Text;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The facade, fed as the game would, with what it asked of the game written down. */
final class Harness {
    static final String START = "                Protect your bed and destroy the enemy beds.";
    static final String KILLER = "            1st Killer - [VIP] Bob - 7";

    final FakeClock clock = new FakeClock();
    final FakeHttp http = new FakeHttp();
    final FakeSettings settings = new FakeSettings();
    final List<String> did = new ArrayList<>();
    final GooseifyCore core;
    int tick = 1;

    Harness(Path folder) {
        http.answer = TestKit::api;
        settings.set(b -> b.sessionStats(false));
        core = new GooseifyCore(clock, http, folder, settings, Runnable::run);
        core.setSelf("Goose");
    }

    void drain() {
        for (Effect e : core.effects()) {
            switch (e) {
                case Effect.Print p -> did.add("print " + Text.stripColors(p.text()).replace("[Gooseify] ", ""));
                case Effect.Send s -> did.add("send " + s.message());
                case Effect.Notify n -> did.add("notify " + n.title() + "|" + n.body());
            }
        }
    }

    boolean did(String what) { return did.contains(what); }
    long times(String what) { return did.stream().filter(what::equals).count(); }

    void say(String line) {
        core.chat(line, ++tick);
        core.chatBatchEnd();
        drain();
    }

    /** Time passing, with ticks. */
    void pass(long ms) {
        for (long t = 0; t < ms; t += 50) {
            clock.advance(50);
            core.tick();
            drain();
        }
    }

    /** Whether `what` happens within ms. */
    boolean within(String what, long ms) {
        for (long t = 0; t < ms && !did(what); t += 50) pass(50);
        return did(what);
    }

    void place(Place place, String id) { place(place, id, GameMode.BEDWARS, ""); }

    void place(Place place, String id, GameMode mode, String modeLine) {
        String title = mode == GameMode.SKYWARS ? "SKYWARS" : mode == GameMode.DUELS ? "DUELS" : "BED WARS";
        List<String> lines = new ArrayList<>(List.of("12/21/26 " + id));
        if (place == Place.PREGAME) lines.addAll(List.of("Map: X", "Players: 2/8"));
        if (place == Place.HUB) lines.add("Level: 1");
        if (place == Place.GAME && mode == GameMode.BEDWARS) lines.addAll(List.of("R Red: 1", "B Blue: 1"));
        if (place == Place.GAME && mode == GameMode.SKYWARS) lines.add("Players left: 9");
        if (place == Place.GAME && mode == GameMode.DUELS) lines.add("Opponent:");
        if (!modeLine.isEmpty()) lines.add("Mode: " + modeLine);
        core.sidebar(place == Place.UNKNOWN ? List.of() : lines, title);
        drain();
    }

    void noSidebar() { core.sidebar(List.of(), ""); }

    void go(String server, Place place, String id) { go(server, place, id, GameMode.BEDWARS, ""); }

    void go(String server, Place place, String id, GameMode mode, String modeLine) {
        say("Sending you to " + server + "!");
        place(place, id, mode, modeLine);
        did.clear();
    }

    Place place() {
        core.tick();
        drain();
        return core.snapshot().place();
    }

    static TabEntry entry(String name) {
        String team = "\u00a7c\u00a7lR \u00a7c";
        return new TabEntry(name, TestKit.uuid(name), team + name, 40);
    }

    /** One reading of the tab list in a game, past the moment it takes to be believed. */
    void tab(String id, String... names) {
        core.tabList(Arrays.stream(names).map(Harness::entry).toList());
        place(Place.GAME, id);
    }

    void startTab(String id, String... names) {
        tab(id, names);
        clock.advance(3000);
        tab(id, names);
        core.tick();
        drain();
    }

    List<String> players() {
        core.tick();
        drain();
        return core.snapshot().players().stream().map(LobbyRow::name).toList();
    }
}
