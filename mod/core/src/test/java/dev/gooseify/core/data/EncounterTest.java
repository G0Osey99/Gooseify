package dev.gooseify.core.data;

import static org.junit.jupiter.api.Assertions.*;

import dev.gooseify.core.TestKit.FakeClock;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.Hypixel;
import dev.gooseify.core.util.Json;
import dev.gooseify.core.util.Store;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EncounterTest {
    @TempDir Path folder;
    private final FakeClock clock = new FakeClock();
    private static final GameMode BED = GameMode.BEDWARS;

    private Encounters open() { return new Encounters(clock, new Store(folder), Runnable::run); }

    private void meet(Encounters e, String name, String uuid, String server) {
        e.record(List.of(new Hypixel.Seen(name, uuid)), server, "Me", BED);
    }

    private int games(String name) throws IOException {
        for (var e : Json.items(Json.parse(Files.readString(folder.resolve("encounters.json"))))) {
            if (Json.str(e, "name").equals(name)) return Json.integer(e, "games", 0);
        }
        return 0;
    }

    private void disk(String json) throws IOException { Files.writeString(folder.resolve("encounters.json"), json); }

    private static String entry(String name, String uuid, int games, long last) {
        return "{\"name\":\"" + name + "\",\"uuid\":\"" + uuid + "\",\"games\":" + games + ",\"first\":5,\"last\":" + last
                + ",\"server\":\"m1\",\"mode\":\"bedwars\"}";
    }

    @Test
    void anAccountKeepsItsHistoryUnderANewName() throws IOException {
        disk("[{\"name\":\"Old\",\"games\":3,\"first\":1,\"last\":2,\"server\":\"mini0\"}]");
        var e = open();
        for (String server : new String[] {"mini1", "m1", "mini2"}) meet(e, "Them", "", server);
        e.record(List.of(new Hypixel.Seen("Them", "")), "mini2", "Me", GameMode.DUELS); // the mode came late
        assertEquals(2, e.count());
        assertEquals(1, e.timesBefore("them", "", "mini2"));
        meet(e, "Them", "id-1", "mini3");
        meet(e, "Renamed", "id-1", "mini4");
        assertEquals(2, e.count());
        assertEquals(3, e.timesBefore("Renamed", "id-1", "m4"));
        assertEquals(0, e.timesBefore("Them", "id-2", "m4"));
        e.flush();
        assertTrue(games("Old") == 3 && games("Renamed") == 4);
    }

    @Test
    void anotherGamesMeetingsAreAddedUp() throws IOException {
        var e = open();
        meet(e, "Renamed", "id-1", "mini1");
        e.flush();
        disk("[" + entry("Renamed", "id-1", 6, clock.epochSeconds()) + "," + entry("Other", "id-3", 1, clock.epochSeconds()) + "]");
        meet(e, "Renamed", "id-1", "mini5");
        e.flush();
        assertTrue(games("Renamed") == 7 && games("Other") == 1);
        assertEquals(2, e.count());
        assertEquals(6, e.timesBefore("Renamed", "id-1", "m5"));
        meet(e, "Renamed", "id-1", "mini6");
        e.flush();
        assertEquals(8, games("Renamed"));
    }

    @Test
    void oneHistoryWhicheverComesFirst() throws IOException {
        long now = clock.epochSeconds();
        String account = entry("New", "id-5", 11, now - 90), byName = entry("New", "", 1, now);
        for (String both : new String[] {account + "," + byName, byName + "," + account}) {
            disk("[" + both + "]");
            assertEquals(12, open().timesBefore("New", "id-5", ""));
        }
    }

    @Test
    void damagedIsKeptAsideAndHalfACharacterSaves() throws IOException {
        disk("[{");
        var e = open();
        try (var files = Files.list(folder)) {
            assertEquals(1, files.filter(f -> f.getFileName().toString().startsWith("encounters.damaged-")).count());
        }
        meet(e, "\ud800", "", "mini8");
        e.flush();
        e.clear();
        e.flush();
        assertEquals(0, Json.items(Json.parse(Files.readString(folder.resolve("encounters.json")))).size());
    }

    @Test
    void backupsNeverCountAGameTwiceOrOverwriteNewer() {
        var notes = new Notes(clock, new Store(folder), Runnable::run);
        var met = open();
        var backup = new Backup(clock, new Store(folder), notes, met);
        meet(met, "Mate", "id-mate", "mini70");
        meet(met, "Mate", "id-mate", "mini71");
        notes.set(new Note("Kept", "id-kept", Note.Mark.GOOD, "first", 0, false));
        String file = backup.export();
        assertEquals("Nothing new in it", backup.restore(file));
        assertEquals(2, met.timesBefore("Mate", "id-mate", ""));
        new Store(backup.folder()).write("other.json", "{\"gooseifyBackup\":1,\"notes\":[{\"name\":\"Kept\",\"uuid\":\"id-kept\",\"mark\":\"good\","
                + "\"text\":\"older\",\"at\":5},{\"name\":\"Added\",\"uuid\":\"id-added\",\"mark\":\"avoid\",\"text\":\"from there\","
                + "\"at\":7}],\"encounters\":[{\"name\":\"Mate\",\"uuid\":\"id-mate\",\"games\":9,\"first\":3,\"last\":4,\"server\":\"m2\"}]}");
        assertEquals("Added or updated 1 note and 1 player", backup.restore("other.json"));
        assertEquals("first", notes.find("Kept", "", false).orElseThrow().text());
        assertEquals(Note.Mark.AVOID, notes.find("Added", "", false).orElseThrow().mark());
        assertEquals(9, met.timesBefore("Mate", "id-mate", ""));
        assertEquals("Couldn't read gone.json", backup.restore("gone.json"));
    }
}
