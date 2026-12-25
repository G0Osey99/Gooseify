package dev.gooseify.core.parse;

import static org.junit.jupiter.api.Assertions.*;

import dev.gooseify.core.stats.Duels;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.util.Text;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ParseTest {
    private static final String S = "\u00a7";

    private static Sidebar read(String title, String... lines) {
        return Sidebar.read(List.of(lines).stream().map(Sidebar::text).toList(), title);
    }

    @Test
    void stripColors() {
        assertEquals("[Gooseify] hello", Text.stripColors(S + "6[Gooseify] " + S + "rhello"));
        assertEquals("no codes", Text.stripColors("no codes"));
        assertEquals(S, Text.stripColors(S));
    }

    @Test
    void chatSender() {
        assertEquals("Notch", ChatLines.sender("[150\u272b] [MVP+] Notch: gg"));
        assertEquals("Some_Guy", ChatLines.sender("Party > [VIP] Some_Guy: hi"));
        assertEquals("Player1", ChatLines.sender("Guild > Player1 [TAG]: hello"));
        assertEquals("Friend", ChatLines.sender("From [MVP+] Friend: yo"));
        assertEquals("Plain", ChatLines.sender("Plain: no rank"));
        assertEquals("Bob", ChatLines.sender("TEAM > [RED] [VIP] Bob: hi"));
        assertEquals("Dog", ChatLines.sender("[SHOUT] [RED] [MVP+] Dog: hi"));
        for (String line : List.of("ONLINE: a, b, c", "[NPC] Bed Wars: welcome", "Someone has joined (3/8)!",
                "Protect your bed and destroy the enemy beds.", "Winner: Red", "Winners: Bob, Al", "Kills: 3",
                "Leader: [MVP+] X", "Discord: https://x", "Team: hi")) {
            assertEquals("", ChatLines.sender(line), line);
        }
        assertTrue(ChatLines.isPrivate("Party > [VIP] Some_Guy: hi"));
        assertFalse(ChatLines.isPrivate("[MVP+] Notch: From here"));
    }

    @Test
    void serverLines() {
        assertTrue(ChatLines.isServerLine("Red Bed: Reveal trap set off by Bob from Blue team!"));
        assertFalse(ChatLines.isServerLine("[RED] Bed: Reveal trap set off by Bob"));
        assertTrue(ChatLines.duelEnded("                 Sumo Duel - 00:27"));
        assertFalse(ChatLines.duelEnded("[MVP+] Bob: WINNER!"));
        assertEquals("m12A", ChatLines.shortServer("mini12A"));
    }

    @Test
    void partyInvite() {
        String dashes = "-".repeat(53), more = "\nYou have 60 seconds to accept. Click here to join!\n" + dashes;
        var own = ChatLines.partyInvite(dashes + "\n[MVP+] Larkspur_ has invited you to join their party!" + more);
        assertEquals(new ChatLines.PartyInvite("Larkspur_", ""), own.orElseThrow());
        var other = ChatLines.partyInvite(dashes + "\nEmberVale has invited you to join [VIP] Mossbank's party!" + more);
        assertEquals(new ChatLines.PartyInvite("EmberVale", "Mossbank"), other.orElseThrow());
        assertTrue(ChatLines.partyInvite("[MVP+] Troll: Larkspur_ has invited you to join their party!").isEmpty());
        assertTrue(ChatLines.partyInvite("[MVP+] Larkspur_ has invited Mossbank to the party! They have 60 seconds to accept.").isEmpty());
        assertTrue(ChatLines.partyInvite("").isEmpty());
    }

    @Test
    void lookupCommand() {
        assertEquals("Larkspur_", ChatLines.lookupCommand("/gs Larkspur_").orElseThrow());
        assertEquals("Larkspur_", ChatLines.lookupCommand(" /GS   Larkspur_  ").orElseThrow());
        assertEquals("", ChatLines.lookupCommand("/gs").orElseThrow());
        assertEquals("", ChatLines.lookupCommand("/gs two names").orElseThrow());
        assertEquals("", ChatLines.lookupCommand("/gs seventeen_letters").orElseThrow());
        assertTrue(ChatLines.lookupCommand("/gsmith Larkspur_").isEmpty());
        assertTrue(ChatLines.lookupCommand("gg /gs Larkspur_").isEmpty());
        assertTrue(ChatLines.lookupCommand("").isEmpty());
    }

    @Test
    void sidebarPlaces() {
        assertEquals(Place.UNKNOWN, Sidebar.read(List.of(), "").place());
        var pregame = read("", "12/21/26 m181CJ", "Map: Lighthouse", "Players: 3/8", "Waiting...");
        assertEquals("Lighthouse", pregame.map());
        assertEquals(Place.PREGAME, pregame.place());
        assertEquals("m181CJ", pregame.serverId());
        assertEquals(Place.GAME, read("", "12/21/26 m181CJ", "R Red: 12", "B Blue: 9", "Kills: 0").place());
        var hub = read("", "Rank: VIP", "Level: 120", "Lobby: 3");
        assertEquals(Place.HUB, hub.place());
        assertEquals(GameMode.BEDWARS, hub.mode());
        assertEquals("", hub.serverId());
    }

    @Test
    void bedwarsSidebar() {
        var s = read("BED WARS", S + "712/21/26 m1A", "Emerald II in 1:22", S + "cR " + S + "fRed: " + S + "a\u2713 YOU",
                "B Blue: 1", "G Green: \u2717", "Kills: 0");
        assertEquals(Place.GAME, s.place());
        assertEquals(List.of(new Sidebar.Team('R', true, 0, true), new Sidebar.Team('B', false, 1, false),
                new Sidebar.Team('G', false, 0, false)), s.beds());
        assertEquals("Emerald II", s.event());
        assertEquals(82, s.eventIn());
        assertEquals(720 - 82, s.gameTime());
        assertEquals(1440, read("BED WARS", "Bed Gone in 6:00", "R Red: +").gameTime());
        assertEquals(-1, read("BED WARS", "Diamond III in 9:00", "R Red: +").gameTime());
        assertFalse(s.dream() || s.privateGame());
        assertEquals(2, lobby("Doubles").bedwars());
        assertEquals(3, lobby("3v3v3v3").bedwars());
        assertTrue(!lobby("4v4").dream() && lobby("4v4").bedwars() == 5);
        assertTrue(lobby("Rush Doubles").dream() && lobby("Rush Doubles").bedwars() == 0);
        assertTrue(read("BED WARS", "12/21/26 m1A [P]", "R Red: +").privateGame());
    }

    private static Sidebar lobby(String mode) {
        return read("BED WARS", "12/21/26 m1A", "Map: X", "Players: 3/16", "Mode: " + mode);
    }

    @Test
    void sidebarTitles() {
        String[] pregame = {"12/21/26 m181CJ", "Map: Lighthouse", "Players: 3/8"}, game = {"R Red: 12", "B Blue: 9"};
        assertEquals(Place.PREGAME, read("BED WARS", pregame).place());
        assertEquals(Place.GAME, read("BED WARS", game).place());
        assertEquals(Place.HUB, read("MURDER MYSTERY", pregame).place());
        assertEquals("m181CJ", read("MURDER MYSTERY", pregame).serverId());
        var classic = read("MURDER MYSTERY", "12/21/26 m1A", "Map: Tomb", "Players: 3/16", "Mode: Classic");
        assertTrue(classic.place() == Place.HUB && classic.mode() != GameMode.DUELS);
        assertNotEquals(GameMode.DUELS, read("WARLORDS", "Map: X", "Players: 3/16", "Mode: Capture the Flag").mode());
        var later = read("BED WARS", "Emerald III in 2:10", "R Red: 1", "B Blue: 1", "G Green: 1", "Y Yellow: 1");
        assertTrue(later.diamondTier() == 3 && later.emeraldTier() == 2 && later.teams() == 4);
        assertEquals(1, read("BED WARS", "Diamond II in 5:59", "R Red: 1").diamondTier());
        assertFalse(read("BED WARS", "Map: X", "Players: 3/8", "Mode: Solo").teamMode());
        assertTrue(read("BED WARS", "Map: X", "Players: 3/16", "Mode: Doubles").teamMode());
        assertTrue(read("BED WARS", "21/12/26 m1A", "R Rot: ", "B Blau: ", "G Grn: ").foreign());
        assertFalse(read("BED WARS", "12/21/26 L4C", "Level: 120", "Progress: 900/5k", "Tickets: 12/75").foreign());
    }

    @Test
    void skywarsAndDuelsSidebars() {
        var lobby = read("SKYWARS", "12/21/26 L4C", "Your Level: 12", "Total Kills: 90", "Coins: 5,120");
        assertTrue(lobby.mode() == GameMode.SKYWARS && lobby.place() == Place.HUB);
        assertEquals(Place.PREGAME, read("SKYWARS", "12/21/26 m12A", "Players: 3/12", "Waiting...", "Map: Tundra", "Mode: Normal").place());
        var sky = read("SKYWARS", "12/21/26 m12A", "Next Event:", "Refill 2:41", "Players left: 9", "Kills: 1", "Map: Tundra", "Mode: Insane");
        assertTrue(sky.mode() == GameMode.SKYWARS && sky.place() == Place.GAME && sky.duel() == 0);
        for (String title : List.of("DUELS", "SUMO", "")) {
            var d = read(title, "12/21/26 m9Z", "Time Left: 06:12", "Opponent:", "Rival 20", "Mode: Sumo Duel", "Overall Winstreak: 2");
            assertTrue(d.mode() == GameMode.DUELS && d.place() == Place.GAME);
            assertEquals("Sumo", Duels.name(d.duel()));
        }
        var waiting = read("BRIDGE", "12/21/26 m9Z", "Map: Aquatica", "Players: 1/2", "Mode: Bridge Doubles");
        assertTrue(waiting.mode() == GameMode.DUELS && waiting.place() == Place.PREGAME);
        assertEquals("Bridge", Duels.name(waiting.duel()));
        assertEquals(Place.HUB, read("DUELS", "12/21/26 L2A", "Tokens: 10").place());
        // As Hypixel had them on 12/22/26.
        assertEquals(Place.HUB, read("DUELS", "12/22/26 L2E", "", "Duel other players with:", "/duel <player>", "", "Tokens: 44,277", "", "Overall Winstreak: 1",
                "Best Winstreak: 13", "", "Overall Wins: 977", "Overall Kills: 530", "", "www.hypixel.net").place());
        var bridge = read("DUELS", "12/22/26 m26CU", "", "Time Left: 14:47", "", "[R] \u2b24\u2b24\u2b24\u2b24\u2b24", "[B] \u2b24\u2b24\u2b24\u2b24\u2b24", "", "Kills: 0", "Goals: 0", "",
                "Mode: Bridge Duel", "Overall Winstreak: 1", "Mode Winstreak: 2", "", "www.hypixel.net");
        assertTrue(bridge.mode() == GameMode.DUELS && bridge.place() == Place.GAME);
        assertEquals(GameMode.DUELS, read("SKYWARS", "Mode: SkyWars Duel", "Players left: 2").mode());
        assertEquals(GameMode.DUELS, read("BED WARS DUEL", "R Red: 1", "B Blue: 1", "Mode: Bed Wars Duel").mode());
        assertEquals(GameMode.SKYWARS, read("SKYWARS", "Players left: 9", "Mode: Doubles").mode());
    }

    @Test
    void liveGame() {
        var g = new LiveGame();
        java.util.function.Predicate<String> player = Set.of("Me", "Bob", "Al")::contains;
        g.onLine("Bob was killed by Me.", player, "Me", 1000);
        assertEquals(1, g.yours().kills());
        assertEquals(5, g.respawnIn("Bob", 1000));
        assertEquals(3, g.respawnIn("Bob", 3500));
        assertEquals(0, g.respawnIn("Bob", 6000));
        g.onLine("Al fell into the void.", player, "Me", 1000);
        assertTrue(g.respawnIn("Al", 1000) == 5 && g.yours().kills() == 1);
        g.onLine("Bob's heart was broken by Me. FINAL KILL!", player, "Me", 2000);
        assertTrue(g.yours().finals() == 1 && g.yours().kills() == 1 && g.out("Bob") && g.respawnIn("Bob", 2000) == 0);
        g.onLine("Me was killed by Al.", player, "Me", 1000);
        assertTrue(g.yours().kills() == 1 && g.respawnIn("Me", 1000) == 5);
        g.onLine("BED DESTRUCTION > Red Bed was iced by Me!", player, "Me", 1000);
        g.onLine("BED DESTRUCTION > Your Bed was iced by Al!", player, "Me", 1000);
        assertEquals(1, g.yours().beds());
        var before = g.yours();
        for (String other : List.of("Al disconnected.", "Al reconnected.", "Al purchased Sharpened Swords",
                "Al was removed from your party because they disconnected.", "Stranger was killed by Me.", "Me2 was killed by Al.")) {
            g.onLine(other, player, "Me", 90_000);
        }
        assertEquals(before, g.yours());
        assertTrue(g.respawnIn("Al", 90_000) == 0 && g.respawnIn("Me2", 90_000) == 0);
        g.clear();
        assertFalse(g.out("Bob"));
        assertEquals(LiveGame.Tally.NONE, g.yours());
    }

    @Test
    void kills() {
        java.util.function.Predicate<String> player = Set.of("Me", "Bob", "Al_1")::contains;
        assertEquals(new Kill("Bob", "Al_1", false, 18), Kill.read("Bob was killed by Al_1.", player).orElseThrow());
        assertEquals(new Kill("Bob", "Al_1", true, 26), Kill.read("Bob's heart was broken by Al_1. FINAL KILL!", player).orElseThrow());
        assertEquals("Al_1", Kill.read("Bob was Al_1's final #1,204. FINAL KILL!", player).orElseThrow().killer());
        assertEquals(new Kill("Al_1", "", false, -1), Kill.read("Al_1 fell into the void.", player).orElseThrow());
        // Somebody the player list doesn't have did it: still a death.
        assertEquals("", Kill.read("Bob was killed by Stranger.", player).orElseThrow().killer());
        for (String other : List.of("", " ", "Bob", "Bob.", "Bob disconnected.", "Bob joined the party.", "Bob has left the party.", "Stranger was killed by Bob.",
                "[VIP] Bob: Me was killed by Al_1.", "Bob: Me was killed by Al_1.", "Bob was killed by Al_1", "BED DESTRUCTION > Red Bed was iced by Bob!")) {
            assertTrue(Kill.read(other, player).isEmpty(), other);
        }
    }

    @Test
    void colourOfAWord() {
        String line = "\u00a7cBob \u00a77was killed by \u00a79\u00a7lAl\u00a77. \u00a7b\u00a7lFINAL KILL!";
        String plain = ChatLines.clean(line);
        assertEquals('c', ChatLines.colourAt(line, 0));
        assertEquals('9', ChatLines.colourAt(line, plain.indexOf("Al")));
        assertEquals('b', ChatLines.colourAt(line, plain.indexOf("FINAL")));
        assertEquals('f', ChatLines.colourAt("Bob", 1));
        assertEquals('f', ChatLines.colourAt("\u00a7cRed \u00a7rBob", 4));
    }

    @Test
    void partyList() {
        var p = new PartyList();
        java.util.function.Consumer<String> say = line -> p.onLine(line, "Me");
        say.accept("[MVP+] Al joined the party.");
        assertTrue(p.has("Al") && p.size() == 1);
        say.accept("[VIP] Bob: Cat joined the party.");
        assertFalse(p.has("Cat"));
        say.accept("[MVP+] Al has left the party.");
        assertEquals(0, p.size());
        say.accept("You have joined [MVP++] Al's party!");
        say.accept("You'll be partying with: Bob, [VIP] Cat");
        assertTrue(p.has("Al") && p.has("Bob") && p.has("Cat") && p.size() == 3);
        say.accept("The party was transferred to Bob because [MVP++] Al left");
        assertTrue(!p.has("Al") && p.size() == 2);
        say.accept("Party Members (3)\n\nParty Leader: [MVP+] Dee \u25cf\nParty Members: Me \u25cf [VIP] Eve \u25cf");
        assertTrue(p.has("Dee") && p.has("Eve") && !p.has("Bob") && !p.has("Me") && p.size() == 2);
        say.accept("Party > [MVP+] Fay: hi");
        assertTrue(p.has("Fay"));
        say.accept("You left the party.");
        assertEquals(0, p.size());
        say.accept("Al joined the party.");
        say.accept("[MVP+] Al has disbanded the party!");
        assertEquals(0, p.size());
        say.accept("Al joined the party.");
        p.onLine("hello", "Alt");
        assertEquals(0, p.size());
    }

    @Test
    void teamRoster() {
        var r = new Rosters.Teams();
        assertTrue(r.isPlayer("5gi0959085", (char) 0, "Me"));
        assertFalse(r.known());
        r.see("5gi0959085", (char) 0);
        r.see("Rival", 'R');
        assertTrue(r.known());
        assertFalse(r.isPlayer("5gi0959085", (char) 0, "Me"));
        assertTrue(r.isPlayer("Late", 'B', "Me"));
        assertTrue(r.isPlayer("Rival", (char) 0, "Me"));
        assertTrue(r.isPlayer("Me", (char) 0, "Me"));
        r.clear();
        assertTrue(r.isPlayer("vs08r6jxn4", (char) 0, "Me"));
    }

    @Test
    void tooHigh() {
        assertTrue(ChatLines.tooHigh("Build height limit reached!"));
        assertFalse(ChatLines.tooHigh("Goose: Build height limit reached!"));
        assertFalse(ChatLines.tooHigh("Build limit reached!"));
        assertFalse(ChatLines.tooHigh("You cannot build any further down!"));
    }

    @Test
    void traps() {
        assertTrue(ChatLines.trapWentOff("your alarm trap was set off!"));
        assertTrue(ChatLines.trapWentOff("trap triggered! your it's a trap! has been set off"));
        assertFalse(ChatLines.trapWentOff("notch purchased it's a trap"));
        assertFalse(ChatLines.trapWentOff("trap queue: 1/3"));
        assertEquals("Miner Fatigue Trap", ChatLines.trapName("your miner fatigue trap was set off"));
        assertEquals("", ChatLines.trapName("trap triggered!"));
        assertEquals("Blindness Trap", ChatLines.trapName("your blindness trap has been set off!"));
        assertTrue(ChatLines.trapName("it's a trap! (blindness and slowness) was set off").startsWith("It's a Trap"));
        assertEquals("Red team", ChatLines.trapSetOffBy("Reveal trap set off by Red team!"));
        assertEquals("", ChatLines.trapSetOffBy("Your Alarm Trap has been set off!"));
    }

    @Test
    void teamColorAndLetter() {
        assertEquals('c', Sidebar.teamColor(S + "c" + S + "lR " + S + "cGooseling"));
        assertEquals('9', Sidebar.teamColor(S + "lB " + S + "9Name"));
        assertEquals(0, Sidebar.teamColor("Plain"));
        assertEquals('a', Sidebar.teamColor(S + "Ax"));
        assertEquals('R', Sidebar.teamLetter(S + "c" + S + "lR " + S + "cGooseling"));
        assertEquals(0, Sidebar.teamLetter(S + "7Gooseling"));
        assertEquals(0, Sidebar.teamLetter(S + "6[MVP+] Gooseling"));
        assertEquals('B', Sidebar.teamLetter("B Name"));
    }

    @Test
    void generatorTimers() {
        assertEquals(50, Generators.interval(false, 2, false));
        assertEquals(40, Generators.interval(false, 2, true));
        assertEquals(12, Generators.interval(true, 3, true));
        var emerald = new Generators.Clock(false);
        assertEquals(-1, away(emerald, 1, true, 1000).seconds());
        beside(emerald, 10, "I", true, 1000);
        assertEquals(6, away(emerald, 1, true, 5000).seconds());
        assertTrue(away(emerald, 1, true, 5000).estimated());
        assertEquals(50, away(emerald, 1, true, 16_000).seconds());
        var up = away(emerald, 2, true, 56_000);
        assertEquals("II", up.tier());
        assertEquals(10, up.seconds());
        assertEquals(35, away(emerald, 2, true, 71_000).seconds());
        var eight = new Generators.Clock(false);
        beside(eight, 10, "I", false, 1000);
        assertEquals(60, away(eight, 1, false, 16_000).seconds());
        var odd = new Generators.Clock(true);
        beside(odd, 1, "I", false, 1000);
        beside(odd, 44, "I", false, 2000);
        assertEquals(44, away(odd, 1, false, 47_000).seconds());
    }

    @Test
    void generatorsGoByTheTimetableUntilOneIsSeen() {
        var clock = new Generators.Clock(true);
        var g = clock.update(Generators.Generator.NONE, 1, false, 1000, new Generators.Scheduled(12, 30, false));
        assertEquals(new Generators.Generator(0, 12, "I", true), g);
        g = clock.update(new Generators.Generator(1, 20, "I", false), 1, false, 2000, new Generators.Scheduled(11, 30, true));
        assertEquals(new Generators.Generator(1, 20, "I", false), g);
        // Away again: it counts on from what it saw, with the timetable's time between spawns.
        assertEquals(24, clock.update(Generators.Generator.NONE, 1, false, 24_000, new Generators.Scheduled(3, 26, true)).seconds());
        // A tier later, a time that came from a generator beats counting on.
        assertEquals(9, clock.update(Generators.Generator.NONE, 2, false, 25_000, new Generators.Scheduled(9, 23, true)).seconds());
    }

    private static Generators.Generator away(Generators.Clock c, int tier, boolean four, long now) {
        return c.update(Generators.Generator.NONE, tier, four, now, Generators.Scheduled.UNKNOWN);
    }

    private static void beside(Generators.Clock c, int seconds, String tier, boolean four, long now) {
        var g = c.update(new Generators.Generator(1, seconds, tier, false), 0, four, now, Generators.Scheduled.UNKNOWN);
        assertEquals(seconds, g.seconds());
        assertFalse(g.estimated());
    }

    @Test
    void floatingText() {
        var texts = List.of(t(S + "b" + S + "lDiamond", 10, 10), t(S + "eTier " + S + "cII", 10, 10),
                t(S + "eSpawns in " + S + "c23" + S + "e seconds!", 10, 10), t("Diamond", 50, 10), t("Tier II", 50, 10),
                t("Spawns in 23 seconds!", 50, 10), t("Emerald", 0, 0), t("Tier I", 0, 0),
                t("Spawns in 41 seconds!", 0.4, 0), t("Spawns in 5 seconds!", 90, 90));
        var read = Generators.read(texts);
        assertEquals(new Generators.Generator(2, 23, "II", false), read.diamond());
        assertEquals(new Generators.Generator(1, 41, "I", false), read.emerald());
    }

    private static Generators.FloatingText t(String text, double x, double z) {
        return new Generators.FloatingText(x, z, text);
    }

    @Test
    void gameRoster() {
        var r = new Rosters.Game();
        var a = new dev.gooseify.core.stats.Hypixel.Seen("A", "1");
        var b = new dev.gooseify.core.stats.Hypixel.Seen("B", "2");
        for (int i = 0; i < 5; ++i) r.see(List.of(a, b));
        assertEquals(2, r.see(List.of(a)).size());
        assertTrue(r.away("B") && !r.away("A"));
        assertEquals(3, r.see(List.of(a, b, new dev.gooseify.core.stats.Hypixel.Seen("x81hs9s", ""))).size());
        assertEquals(2, r.see(List.of(a, b)).size());
    }
}
