package dev.gooseify.core.data;

import static org.junit.jupiter.api.Assertions.*;

import dev.gooseify.core.TestKit.FakeClock;
import dev.gooseify.core.TestKit.FakeHttp;
import dev.gooseify.core.data.Note.Mark;
import dev.gooseify.core.net.Http;
import dev.gooseify.core.stats.Baselines;
import dev.gooseify.core.stats.Duels;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.GameRecord;
import dev.gooseify.core.stats.Hypixel;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.util.Json;
import dev.gooseify.core.util.Store;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DataTest {
    @TempDir Path folder;
    private final FakeClock clock = new FakeClock();

    private Notes notes() { return new Notes(clock, new Store(folder), Runnable::run); }
    private Encounters encounters() { return new Encounters(clock, new Store(folder), Runnable::run); }
    private static Note note(String name, String uuid, Mark mark, String text) { return new Note(name, uuid, mark, text, 0, false); }

    private int saved(String file) throws IOException {
        return Json.parse(Files.readString(folder.resolve(file))).getAsJsonArray().size();
    }

    @Test
    void notesFollowTheAccount() {
        var notes = notes();
        assertTrue(notes.find("Foe", "", false).isEmpty());
        notes.set(note("Foe", "", Mark.AVOID, "teams with others"));
        notes.set(note("Pal", "id-Pal", Mark.GOOD, ""));
        notes.set(note("Nobody", "", Mark.NONE, ""));
        assertEquals(2, notes.count());
        assertEquals(Mark.AVOID, notes.find("foe", "", false).orElseThrow().mark());
        assertTrue(notes.find("Foe", "id-1", false).isPresent());
        assertEquals("teams with others", notes.find("Renamed", "id-1", false).orElseThrow().text());
        assertTrue(notes.find("Foe", "id-2", false).isEmpty());
        assertTrue(notes.find("Foe", "", false).isEmpty());
        assertTrue(notes.find("Pal", "id-other", false).isEmpty());
        notes.set(note("Renamed", "", Mark.NONE, "sorted it out"));
        assertEquals(2, notes.count());
        assertEquals("id-1", notes.find("Renamed", "", false).orElseThrow().uuid());
        assertEquals(1, notes.all("SORTED").size());
        notes.set(note("Odd", "", Mark.NONE, "bad \ud800 text"));
        assertEquals(3, notes().count());
        assertEquals(Mark.GOOD, notes().find("Pal", "", false).orElseThrow().mark());
        notes.remove(note("Odd", "", Mark.NONE, ""));
        assertEquals(2, notes.count());
    }

    @Test
    void nickNotesStayWithTheNick() {
        var notes = notes();
        notes.set(note("Pal", "id-Pal", Mark.GOOD, ""));
        notes.set(note("Ghost", "", Mark.AVOID, "camps"));
        assertTrue(notes.find("Ghost", "", true).isPresent());
        assertTrue(notes.find("Ghost", "id-ghost", false).isEmpty());
        assertTrue(notes.find("Ghost", "", true).orElseThrow().nick());
        assertTrue(notes.find("Pal", "", true).isEmpty());
        notes.remove(new Note("Ghost", "", Mark.NONE, "", 0, true));
        assertEquals(1, notes.count());
    }

    @Test
    void noteAsATag() {
        var notes = notes();
        notes.set(note("Pal", "", Mark.GOOD, ""));
        var urchin = dev.gooseify.core.stats.Tag.of("Urchin", "S", "Sniper", "", 0);
        var tagged = notes.tagged(PlayerStats.blank("Pal", PlayerStats.State.PENDING).withFirstTag(urchin));
        assertEquals(2, tagged.tags().size());
        assertEquals(Note.SOURCE, tagged.tags().get(0).source());
        assertTrue(tagged.tags().get(0).info());
        assertFalse(note("x", "", Mark.AVOID, "").asTag().info());
    }

    @Test
    void anotherGamesNotesAndAnUnreadableFile() throws IOException {
        var notes = notes();
        notes.set(note("A", "", Mark.GOOD, ""));
        var file = folder.resolve("notes.json");
        var disk = Json.parse(Files.readString(file)).getAsJsonArray();
        disk.add(Json.object("name", "Theirs", "uuid", "", "mark", "good", "text", "", "at", 1));
        Files.writeString(file, Json.write(disk));
        notes.set(note("Mine", "", Mark.GOOD, ""));
        assertEquals(3, notes.count());
        assertEquals(3, saved("notes.json"));
        // A folder in the file's place: nothing is lost, and what's written meanwhile is saved after.
        Files.move(file, folder.resolve("kept"));
        Files.createDirectories(file.resolve("x"));
        notes.set(note("Meanwhile", "", Mark.AVOID, ""));
        assertTrue(notes.find("Meanwhile", "", false).isPresent());
        assertTrue(notes.unsaved());
        Files.delete(file.resolve("x"));
        Files.delete(file);
        Files.move(folder.resolve("kept"), file);
        notes.flush();
        assertEquals(4, saved("notes.json"));
        assertFalse(notes.unsaved());
    }

    @Test
    void damagedNotesAreKept() throws IOException {
        Files.writeString(folder.resolve("notes.json"), "[{\"name\": ");
        assertEquals(0, notes().count());
        try (var files = Files.list(folder)) {
            assertEquals(1, files.filter(f -> f.getFileName().toString().startsWith("notes.damaged-")).count());
        }
    }

    private static List<Hypixel.Seen> seen(String... names) {
        return java.util.Arrays.stream(names).map(n -> new Hypixel.Seen(n, "")).toList();
    }

    @Test
    void encountersCountGamesBefore() {
        var met = encounters();
        met.record(seen("Bob", "Me"), "mini1A", "Me", GameMode.BEDWARS);
        assertEquals(1, met.count());
        assertEquals(0, met.timesBefore("Bob", "", "m1A"));
        assertEquals(1, met.timesBefore("Bob", "", "m2B"));
        met.record(seen("Bob"), "m1A", "Me", GameMode.BEDWARS); // the same game
        assertEquals(1, met.timesBefore("Bob", "", "m2B"));
        clock.advance(60 * 60_000);
        met.record(seen("Bob"), "mini2B", "Me", GameMode.BEDWARS);
        assertEquals(1, met.timesBefore("Bob", "", "m2B"));
        assertEquals("Bob", met.recent("bo", 10).get(0).name());
        met.tick();
        clock.advance(5000);
        met.tick();
        assertEquals(1, encounters().count());
        met.clear();
        met.flush();
        assertEquals(0, encounters().count());
    }

    @Test
    void backupsMerge() {
        var notes = notes();
        var met = encounters();
        notes.set(note("Foe", "", Mark.AVOID, "x"));
        met.record(seen("Bob"), "mini1A", "Me", GameMode.BEDWARS);
        var backup = new Backup(clock, new Store(folder), notes, met);
        String file = backup.export();
        assertEquals(List.of(file), backup.list());
        assertEquals("Nothing new in it", backup.restore(file));
        notes.remove(note("Foe", "", Mark.NONE, ""));
        met.clear();
        assertEquals("Added or updated 1 note and 1 player", backup.restore(file));
        assertEquals(1, notes.count());
        assertEquals(1, met.count());
        assertTrue(backup.restore("../notes.json").startsWith("Couldn't read"));
        new Store(backup.folder()).write("odd.json", "{}");
        assertEquals("odd.json isn't a Gooseify backup", backup.restore("odd.json"));
    }

    private static LiveCounts.Counts counts(int finals, int deaths, int beds, int lost) {
        return new LiveCounts.Counts(finals, deaths, beds, lost);
    }

    @Test
    void liveCounts() {
        var c = new LiveCounts();
        c.fetched(counts(100, 50, 10, 5), 0);
        c.count(LiveCounts.Event.FINAL);
        assertEquals(100, c.now().finals());
        c.gameStarted(10);
        c.count(LiveCounts.Event.FINAL);
        c.count(LiveCounts.Event.FINAL);
        assertEquals(102, c.now().finals());
        c.fetched(counts(100, 50, 10, 5), 60);
        assertEquals(102, c.now().finals());
        c.leftServer(100);
        c.fetched(counts(100, 50, 10, 5), 105);
        assertEquals(102, c.now().finals());
        c.fetched(counts(102, 50, 10, 5), 110);
        assertEquals(102, c.now().finals());
        c.gameStarted(200);
        c.count(LiveCounts.Event.FINAL);
        c.count(LiveCounts.Event.FINAL);
        c.leftServer(300);
        c.fetched(counts(103, 50, 10, 5), 305);
        assertEquals(104, c.now().finals());
        c.fetched(counts(103, 50, 10, 5), 390);
        assertEquals(103, c.now().finals());
        c.gameStarted(400);
        c.count(LiveCounts.Event.FINAL);
        c.leftServer(500);
        c.gameStarted(520);
        c.count(LiveCounts.Event.FINAL);
        c.count(LiveCounts.Event.BED);
        c.fetched(counts(103, 50, 10, 5), 600);
        assertEquals(104, c.now().finals());
        assertEquals(11, c.now().beds());
    }

    @Test
    void sessionBasesCoverEveryMode() {
        int bridge = Duels.typeFrom("bridge");
        var start = player(10, new GameRecord(3, 40, 90, 41, -1, -1), bridge, new GameRecord(20, 10, 0, 0, 4, 9));
        var now = player(10, new GameRecord(4, 42, 97, 43, -1, -1), bridge, new GameRecord(22, 11, 0, 0, 1, 9));
        var back = Baselines.read(Baselines.write(start), now);
        assertEquals(10, back.overall().finals());
        assertEquals(new GameRecord(1, 2, 7, 2, -1, -1), now.sky().all().since(back.sky().all()));
        assertEquals(new GameRecord(2, 1, 0, 0, 1, 9), now.duels().of(bridge).since(back.duels().of(bridge)));
        var old = Baselines.read(Json.object("finals", 10, "wins", 2), now);
        assertEquals(10, old.overall().finals());
        assertEquals(0, now.sky().all().since(old.sky().all()).games());
        assertEquals(0, now.duels().of(bridge).since(old.duels().of(bridge)).games());
    }

    private static PlayerStats player(int finals, GameRecord sky, int type, GameRecord duel) {
        var types = new java.util.ArrayList<>(Duels.NONE.types());
        types.set(type, duel);
        var b = PlayerStats.blank("P", PlayerStats.State.OK);
        var record = new dev.gooseify.core.stats.BedwarsRecord(finals, 0, 0, 0, 0, 0, -1);
        return new PlayerStats(b.name(), "", "", b.state(), "", false, true, 0, record, b.modes(),
                new dev.gooseify.core.stats.SkyWars(12.5, sky, ""), new Duels(types), b.extras(), b.tagState(), 0);
    }

    private static final String QUESTS = """
            {"quests": {"bedwars": [
              {"id": "weekly", "name": "Weekly Quest: Bed Wars Wins", "requirements": [{"type": "WeeklyResetQuestRequirement"}],
               "objectives": [{"id": "wins", "integer": 50}]},
              {"id": "first", "name": "Daily Quest: First Win of the Day", "objectives": [{"id": "win", "type": "BooleanObjective"}]},
              {"id": "two", "name": "One More Game", "objectives": [{"id": "play", "integer": 2}, {"id": "beds", "integer": 3}]},
              "nonsense"]}}""";

    @Test
    void questProgress() {
        var http = new FakeHttp();
        http.answer = r -> Http.Response.of(500, "");
        var quests = new Quests(clock, http);
        quests.update(Json.parse(""));
        assertFalse(quests.view().ready());
        assertFalse(quests.view().status().isEmpty());
        http.answer = r -> Http.Response.of(200, QUESTS);
        quests.update(Json.parse(""));
        assertFalse(quests.view().ready()); // not asked again at once
        clock.advance(5 * 60_000);
        long now = clock.epochMillis();
        quests.update(Json.parse("{\"first\":{\"completions\":[{\"time\":" + now + "}]},"
                + "\"two\":{\"active\":{\"objectives\":{\"play\":1,\"beds\":9}},\"completions\":[{\"time\":1}]},"
                + "\"weekly\":{\"completions\":[{\"time\":" + (now - 15L * 86_400_000) + "}]}}"));
        var v = quests.view();
        assertTrue(v.ready() && v.quests().size() == 3);
        assertEquals("First Win of the Day", v.quests().get(0).name());
        assertEquals(Quests.Status.DONE, v.quests().get(0).status());
        assertEquals(1, v.quests().get(0).progress());
        assertEquals(Quests.Status.ACTIVE, v.quests().get(1).status());
        assertEquals(4, v.quests().get(1).progress());
        assertEquals(5, v.quests().get(1).target());
        assertTrue(v.quests().get(2).weekly());
        assertEquals(Quests.Status.NOT_STARTED, v.quests().get(2).status());
        for (String odd : new String[] {"", "not json", "[]", "{\"first\":3,\"two\":{\"active\":[],\"completions\":{}}}"}) {
            quests.update(Json.parse(odd));
            assertEquals(Quests.Status.NOT_STARTED, quests.view().quests().get(0).status());
        }
    }

    private static long ms(int month, int day, int hour) {
        return java.time.LocalDateTime.of(2026, month, day, hour, 0).toInstant(java.time.ZoneOffset.UTC).toEpochMilli();
    }

    @Test
    void questResets() {
        assertEquals(ms(12, 21, 5), Quests.resetStartMs(false, ms(12, 21, 18)));
        assertEquals(ms(12, 18, 5), Quests.resetStartMs(true, ms(12, 21, 18)));
        assertEquals(ms(12, 20, 5), Quests.resetStartMs(false, ms(12, 21, 3)));
        assertEquals(ms(7, 1, 4), Quests.resetStartMs(false, ms(7, 1, 12)));
        assertEquals(ms(12, 25, 5), Quests.resetStartMs(true, ms(12, 25, 12)));
    }
}
