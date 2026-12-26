package dev.gooseify.core.game;

import static dev.gooseify.core.game.Harness.KILLER;
import static dev.gooseify.core.game.Harness.START;
import static org.junit.jupiter.api.Assertions.*;

import dev.gooseify.core.parse.Place;
import dev.gooseify.core.stats.GameMode;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GameFlowTest {
    @TempDir Path folder;
    private Harness h;

    @BeforeEach
    void start() {
        h = new Harness(folder);
    }

    private LobbyRow row(String name) {
        h.core.tick();
        return h.core.snapshot().players().stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void aHubIsNotAGame() {
        h.go("mini0H", Place.HUB, "m0H");
        h.say(START);
        h.say("Bob was killed by Goose. FINAL KILL!");
        assertTrue(h.did.isEmpty());
        // One odd sidebar in the middle of a game doesn't wipe it; two in a row mean you left.
        h.go("mini0G", Place.GAME, "m0G");
        h.startTab("m0G", "Bob", "Goose");
        h.say("Bob was killed by Goose. FINAL KILL!");
        assertTrue(row("Bob").out());
        assertEquals(1, h.core.snapshot().tally().finals());
        h.place(Place.HUB, "m0G");
        assertEquals(Place.GAME, h.place());
        h.place(Place.GAME, "m0G");
        h.place(Place.HUB, "");
        assertTrue(row("Bob").out());
        h.place(Place.HUB, "");
        assertEquals(Place.HUB, h.place());
        assertEquals(0, h.core.snapshot().tally().finals());
    }

    @Test
    void knowsYouUnderANick() {
        h.go("mini1D", Place.GAME, "m1D");
        h.core.setListedAs("Nicky");
        h.startTab("m1D", "Nicky", "Bob");
        h.say("Bob was killed by Nicky. FINAL KILL!");
        assertTrue(row("Nicky").self());
        assertFalse(row("Bob").self());
        assertEquals(1, h.core.snapshot().tally().finals());
    }

    @Test
    void followsTheGame() {
        h.go("mini1D", Place.PREGAME, "m1D");
        h.startTab("m1D", "Goose", "Bob", "Al");
        h.say(START);
        h.say("Bob was killed by Goose.");
        h.say("Al was killed by Goose. FINAL KILL!");
        h.say("[VIP] Bob: Bob was killed by Goose.");
        h.core.tick();
        var tally = h.core.snapshot().tally();
        assertTrue(tally.kills() == 1 && tally.finals() == 1);
        assertTrue(row("Bob").respawnIn() > 3 && !row("Bob").out() && row("Al").out());
        h.say("BED DESTRUCTION > Red Bed was iced by Al!");
        assertTrue(h.did("notify Red bed destroyed|Was iced by Al!") == false); // off unless chosen
        h.say("All beds have been destroyed!");
        assertTrue(h.did("notify All beds destroyed|Nobody respawns from here on"));
        h.say("[MVP+] Bob joined the party.");
        assertTrue(row("Bob").inParty());
        h.go("mini1E", Place.PREGAME, "m1E");
        h.core.tick();
        assertEquals(0, h.core.snapshot().tally().kills());
    }

    @Test
    void otherBedsWhenChosen() {
        h.settings.set(b -> b.notices(java.util.EnumSet.allOf(dev.gooseify.core.NoticeKind.class)));
        h.go("mini1D", Place.GAME, "m1D");
        h.say("BED DESTRUCTION > Red Bed was iced by Al!");
        assertTrue(h.did("notify Red bed destroyed|Was iced by Al!"));
        h.say("BED DESTRUCTION > Your Bed was iced by Al!");
        assertTrue(h.did("notify Your bed is gone|Your Bed was iced by Al!"));
    }

    @Test
    void theSizeOfTheGame() {
        h.go("mini1E", Place.PREGAME, "m1E", GameMode.BEDWARS, "Doubles");
        h.place(Place.GAME, "m1E");
        h.core.tick();
        assertEquals(0, h.core.snapshot().playing().bedwars());
        h.settings.set(b -> b.bedwarsModeStats(true));
        h.core.tick();
        assertEquals(2, h.core.snapshot().playing().bedwars());
        h.go("mini1F", Place.PREGAME, "m1F");
        h.core.tick();
        assertEquals(0, h.core.snapshot().playing().bedwars());
    }

    @Test
    void mentionsAndDuelCards() {
        h.go("lobby9", Place.HUB, "L9");
        h.say("[VIP] Bob: hey goose");
        h.pass(500);
        assertTrue(h.did.isEmpty()); // off
        h.settings.set(b -> b.mentionStats(true));
        h.say("[VIP] Bob: gooseling is not a name I know");
        h.say("Goose: goose here");
        h.pass(500);
        assertTrue(h.did.isEmpty());
        h.say("[VIP] Bob: hey goose!");
        h.say("[VIP] Bob: goose?");
        h.pass(500);
        assertEquals(1, h.did.stream().filter(d -> d.startsWith("print Bob said your name")).count());
        h.go("mini9A", Place.PREGAME, "m9A");
        h.say("\u00a77\u00a7kqwerty\u00a7f: goose"); // a name the server hides
        h.pass(500);
        assertTrue(h.did.isEmpty());
        h.say("Cat: goose");
        h.pass(500);
        assertEquals(1, h.did.stream().filter(d -> d.startsWith("print Cat said your name")).count());

        duel("9B");
        assertFalse(h.did.stream().anyMatch(d -> d.startsWith("print Rival")));
        h.settings.set(b -> b.duelCard(true));
        duel("9C");
        assertEquals(1, h.did.stream().filter(d -> d.startsWith("print Rival in Sumo Duels")).count());
        assertFalse(h.did.stream().anyMatch(d -> d.startsWith("print Goose")));
    }

    private void duel(String id) {
        h.go("mini" + id, Place.PREGAME, "m" + id, GameMode.DUELS, "Sumo Duel");
        h.core.tabList(List.of(Harness.entry("Goose"), Harness.entry("Rival")));
        for (int i = 0; i < 3; ++i) {
            h.place(Place.GAME, "m" + id, GameMode.DUELS, "Sumo Duel");
            h.clock.advance(3000);
        }
        h.pass(500);
    }

    @Test
    void trapAlerts() {
        h.go("mini1B", Place.GAME, "m1B");
        h.say("[VIP] Bob: Alarm Trap was set off!");
        assertTrue(h.did.isEmpty());
        h.say("Red Bed: Reveal trap set off by Bob from Blue team!");
        assertEquals(1, h.did.size());
        assertTrue(h.did.get(0).contains("Reveal Trap") && h.did.get(0).contains("by Bob from Blue team"));
        h.core.title("TRAP TRIGGERED!", "Your Blindness Trap has been set off!");
        h.drain();
        assertEquals(1, h.did.size());
    }

    @Test
    void mapAndUpgradesLastAsLongAsTheGame() {
        h.go("mini1B", Place.PREGAME, "m1B");
        assertEquals("X", snapshot().map());
        h.place(Place.GAME, "m1B");
        h.say(Harness.START);
        h.say("Bob purchased Alarm Trap");
        h.say("Goose purchased Reinforced Armor II");
        h.say("Al: Bob purchased Heal Pool");
        assertEquals("X", snapshot().map());
        assertEquals(java.util.List.of("Alarm"), snapshot().upgrades().traps());
        assertEquals(1, snapshot().upgrades().tiers().size());
        h.say("Red Bed: Alarm trap set off by Bob from Blue team!");
        h.core.title("TRAP TRIGGERED!", "Your Alarm Trap has been set off!");
        assertTrue(snapshot().upgrades().traps().isEmpty());

        // Out to a lobby and back into the same game.
        h.go("bedwarslobby1", Place.HUB, "L1");
        assertTrue(snapshot().upgrades().isEmpty() && snapshot().map().isEmpty());
        h.go("mini1B", Place.GAME, "m1B");
        assertEquals("X", snapshot().map());
        assertEquals(1, snapshot().upgrades().tiers().size());

        h.go("mini7C", Place.GAME, "m7C");
        assertTrue(snapshot().upgrades().isEmpty() && snapshot().map().isEmpty());
    }

    @Test
    void learnsHowHighAMapGoes() {
        h.core.buildRefused(100);
        h.go("mini1B", Place.PREGAME, "m1B");
        h.core.buildRefused(100);
        assertEquals(0, snapshot().buildLimit());
        h.place(Place.GAME, "m1B");
        h.core.buildRefused(100);
        assertEquals(100, snapshot().buildLimit());

        duel("5D");
        assertEquals(0, snapshot().buildLimit());
    }

    private Snapshot snapshot() {
        h.core.tick();
        return h.core.snapshot();
    }

    @Test
    void theLobbyFollowsYou() {
        h.go("mini2A", Place.PREGAME, "m2A");
        h.startTab("m2A", "A", "B");
        assertEquals(List.of("A", "B"), h.players());
        for (int i = 0; i < 5; ++i) h.tab("m2A", "A", "B");
        h.tab("m2A", "A");
        assertEquals(2, h.players().size());
        assertTrue(row("B").away() && !row("A").away());
        h.tab("m2A", "A", "B");
        assertFalse(row("B").away());
        h.tab("m2A", "A", "B", "x81hs9s");
        assertEquals(3, h.players().size());
        h.tab("m2A", "A", "B");
        assertEquals(2, h.players().size());

        h.noSidebar();
        h.place(Place.GAME, "m2");
        h.place(Place.GAME, "m2A");
        assertEquals(2, h.players().size());

        // Another server without a word in chat.
        h.place(Place.PREGAME, "m77B");
        h.place(Place.PREGAME, "m77B");
        assertTrue(h.players().isEmpty());

        h.startTab("m77B", "A", "B");
        h.noSidebar();
        assertEquals(2, h.players().size());
        h.clock.advance(5100);
        h.noSidebar();
        assertTrue(h.players().isEmpty());

        // Moving normally, the old sidebar still shows for a moment.
        h.place(Place.GAME, "m77B");
        h.say("Sending you to mini3C!");
        h.place(Place.GAME, "m77B");
        h.startTab("m77B", "A", "B"); // and so does the old tab list
        assertTrue(h.players().isEmpty());
        h.place(Place.PREGAME, "m3C");
        assertTrue(h.players().isEmpty());
        h.startTab("m3C", "A", "B");
        assertEquals(2, h.players().size());

        h.noSidebar();
        h.place(Place.HUB, "");
        h.place(Place.HUB, "");
        assertTrue(h.players().isEmpty());
    }

    @Test
    void partiesFromOneTick() {
        h.go("mini4A", Place.PREGAME, "m4A");
        h.core.stalled(true);
        joins();
        assertTrue(h.did.isEmpty());
        h.core.tick();
        assertTrue(h.core.snapshot().parties().isEmpty());
        h.core.stalled(false);
        joins();
        h.core.tick();
        h.drain();
        assertTrue(h.did("print Party of 3 joined (7/8)"));
        assertEquals(1, h.core.snapshot().parties().size());
    }

    private void joins() {
        ++h.tick;
        for (String line : List.of("aaa has joined (5/8)!", "bbb has joined (6/8)!", "ccc has joined (7/8)!")) {
            h.core.chat(line, h.tick);
        }
        h.core.chatBatchEnd();
        h.drain();
    }

    @Test
    void greetings() {
        h.settings.set(b -> b.autoGg(true).autoGl(true));
        h.go("lobby5", Place.HUB, "L5");
        h.say("[MVP+] Bob: Protect your bed and destroy the enemy beds.");
        assertFalse(h.within("send /ac glhf", 1300));

        h.go("mini5A", Place.PREGAME, "m5A");
        h.place(Place.GAME, "m5A");
        h.say(START);
        assertTrue(h.within("send /ac glhf", 1300), h.place() + " " + h.did);
        h.go("mini5B", Place.PREGAME, "m5B", GameMode.BEDWARS, "Doubles");
        h.place(Place.GAME, "m5B");
        h.say(START);
        assertTrue(h.within("send /shout glhf", 1300));
        h.say(KILLER);
        assertTrue(h.within("send /ac gg", 1300));

        h.go("mini5C", Place.PREGAME, "m5C", GameMode.SKYWARS, "");
        h.place(Place.GAME, "m5C", GameMode.SKYWARS, "");
        assertTrue(h.within("send /ac glhf", 1300));
        h.go("mini5D", Place.PREGAME, "m5D", GameMode.DUELS, "Bridge Duel");
        h.place(Place.GAME, "m5D", GameMode.DUELS, "Bridge Duel");
        assertTrue(h.within("send /ac glhf", 1300) && !h.did("send /ac gg"));
        h.say("                            Bridge Duel - 05:31");
        h.say("             WINNER! Goose   Bob");
        assertTrue(h.within("send /ac gg", 1300));
        h.pass(2000);
        assertEquals(1, h.times("send /ac gg"));
        h.say("Sending you to mini5F!");
        h.place(Place.GAME, "m5D", GameMode.DUELS, "Bridge Duel");
        h.place(Place.PREGAME, "m5F", GameMode.SKYWARS, "");
        h.did.clear();
        h.place(Place.GAME, "m5F", GameMode.SKYWARS, "");
        assertTrue(h.within("send /ac glhf", 1300));
        h.go("mini5E", Place.GAME, "m5E", GameMode.SKYWARS, "");
        assertFalse(h.within("send /ac glhf", 1300));
    }

    @Test
    void everythingIsOffUntilTurnedOn() {
        h.go("mini5A", Place.PREGAME, "m5A");
        h.place(Place.GAME, "m5A");
        h.say(START);
        h.say(KILLER);
        h.pass(10_000);
        assertTrue(h.did.stream().noneMatch(d -> d.startsWith("send")), h.did.toString());
    }

    private static final String LOCRAW = "{\"server\":\"mini1A\",\"gametype\":\"BEDWARS\",\"mode\":\"BEDWARS_EIGHT_ONE\"}";
    private static final String PLAY = "send /play bedwars_eight_one";

    @Test
    void requeueGoesToThisGamesMode() {
        h.settings.set(b -> b.autoRequeue(true).requeueDelaySeconds(0.2));
        h.go("mini6A", Place.GAME, "m6A");
        assertTrue(h.within("send /locraw", 3000));
        assertTrue(h.core.chat(LOCRAW, ++h.tick)); // ours: hidden
        assertFalse(h.core.chat(LOCRAW, ++h.tick)); // you asked
        h.pass(1000); // one line a second
        h.say(KILLER);
        assertTrue(h.within(PLAY, 600));
        h.go("mini6B", Place.HUB, "m6B"); // a game Gooseify doesn't cover
        h.say(KILLER);
        assertFalse(h.within(PLAY, 600));
        h.go("mini6E", Place.GAME, "m6E");
        h.say("Sending you to mini6F!");
        h.did.clear();
        h.place(Place.GAME, "m6E");
        assertFalse(h.within("send /locraw", 2500)); // the server you left would answer
        h.place(Place.HUB, "m6F");
        h.say(KILLER);
        assertFalse(h.within(PLAY, 600));
        h.go("mini6C", Place.GAME, "m6C");
        h.say(KILLER);
        assertTrue(h.within("print Can't requeue: the mode isn't known yet.", 600));
        assertFalse(h.did(PLAY));
    }

    @Test
    void requeueEliminationAndTheMenu() {
        h.settings.set(b -> b.autoRequeue(true).requeueDelaySeconds(0.2));
        h.go("mini1A", Place.GAME, "m1A");
        assertTrue(h.within("send /locraw", 3000));
        h.core.chat(LOCRAW, ++h.tick);
        h.say(START);
        h.say("You have been eliminated!"); // your party may still be playing
        assertFalse(h.within(PLAY, 400));
        h.say(KILLER);
        assertTrue(h.within(PLAY, 1000));
        h.did.clear();
        h.say(KILLER); // once per game
        assertFalse(h.within(PLAY, 1200));
        h.say(START);
        h.say(KILLER);
        h.core.menuOpen(true);
        assertFalse(h.within(PLAY, 1200));
        h.say(START);
        h.say(KILLER); // the menu was open already
        h.core.menuOpen(false);
        assertFalse(h.within(PLAY, 1200));
        h.settings.set(b -> b.requeueOnElimination(true));
        h.say(START);
        h.say("You have been eliminated!");
        assertTrue(h.within(PLAY, 1000));
        h.did.clear();
        h.say(START);
        h.say("You have been eliminated!");
        h.say("Sending you to mini2B!"); // left by yourself first
        assertFalse(h.within(PLAY, 1200));
    }

    @Test
    void anotherLanguageIsSaidOnce() {
        List<String> german = List.of("21/12/26 m1A", "R Rot: 1", "B Blau: 1", "G Grn: 1");
        h.core.sidebar(german, "BED WARS");
        h.drain();
        assertTrue(h.did.isEmpty());
        h.core.sidebar(german, "BED WARS");
        h.core.sidebar(german, "BED WARS");
        h.drain();
        assertEquals(1, h.did.stream().filter(d -> d.startsWith("print Hypixel isn't in English")).count());
    }
}
