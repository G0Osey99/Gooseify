package dev.gooseify.client.apps;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ProcessesTest {
    private static final int EXPLORER = 10, LAUNCHER = 20, GAME = 21, DISCORD = 30, DISCORD_VOICE = 31, DISCORD_SOUNDS = 32, CHROME = 40, CHROME_SOUNDS = 41;

    private final Map<Integer, Processes.One> all = new HashMap<>();
    private final Map<Integer, Long> started = new HashMap<>();
    private final Processes processes = new Processes(all, pid -> started.getOrDefault(pid, 0L), GAME);

    ProcessesTest() {
        add(EXPLORER, 9, "explorer");
        add(LAUNCHER, EXPLORER, "gooseify");
        add(GAME, LAUNCHER, "javaw");
        add(DISCORD, EXPLORER, "discord");
        add(DISCORD_VOICE, DISCORD, "discord");
        add(DISCORD_SOUNDS, DISCORD, "discord");
        add(CHROME, EXPLORER, "chrome");
        add(CHROME_SOUNDS, CHROME, "chrome");
    }

    private void add(int pid, int parent, String id) {
        all.put(pid, new Processes.One(parent, id));
    }

    @Test
    void takesTheFirstProcessOfAnApp() {
        assertEquals(Set.of(DISCORD), processes.of("discord", Set.of(), Set.of(DISCORD_VOICE, DISCORD_SOUNDS, CHROME_SOUNDS)));
        assertEquals(Set.of(CHROME), processes.of("chrome", Set.of(), Set.of(DISCORD_VOICE, DISCORD_SOUNDS, CHROME_SOUNDS)));
        assertEquals("discord", processes.id(DISCORD_VOICE));
        assertNull(processes.id(99));
    }

    @Test
    void anAppStartedTwiceIsStillOne() {
        add(50, EXPLORER, "chrome");
        assertEquals(Set.of(CHROME, 50), processes.of("chrome", Set.of(), Set.of(CHROME_SOUNDS, 50)));
    }

    @Test
    void doesNotHearWhatTheAppStarted() {
        // A link in Discord has started the browser.
        add(CHROME, DISCORD, "chrome");
        Set<Integer> sounding = Set.of(DISCORD_VOICE, DISCORD_SOUNDS, CHROME_SOUNDS);
        assertEquals(Set.of(DISCORD_VOICE, DISCORD_SOUNDS), processes.of("discord", Set.of(), sounding));
        assertEquals(Set.of(DISCORD_VOICE, DISCORD_SOUNDS), processes.of("discord", Set.of(DISCORD), sounding));
        assertEquals(Set.of(CHROME), processes.of("chrome", Set.of(), sounding));
    }

    @Test
    void leavesOutAnAppWithAnotherOneInside() {
        // Spotify plays from its first process, and a link in it has started the browser.
        add(50, EXPLORER, "spotify");
        add(51, 50, "spotify");
        assertEquals(Set.of(50), processes.of("spotify", Set.of(), Set.of(50, CHROME_SOUNDS)));
        add(CHROME, 50, "chrome");
        assertEquals(Set.of(), processes.of("spotify", Set.of(), Set.of(50, CHROME_SOUNDS)));
        assertEquals(Set.of(), processes.of("spotify", Set.of(50), Set.of(50, CHROME_SOUNDS)));
        assertEquals(Set.of(CHROME), processes.of("chrome", Set.of(), Set.of(50, CHROME_SOUNDS)));
        // What another of its processes plays can still be told apart.
        assertEquals(Set.of(51), processes.of("spotify", Set.of(50), Set.of(50, 51, CHROME_SOUNDS)));
        // It's back once the browser is quiet for good.
        assertEquals(Set.of(50), processes.of("spotify", Set.of(), Set.of(50)));
    }

    @Test
    void leavesOutExplorerWithEverythingInside() {
        // The game isn't within it here, as the launcher that started it has ended.
        all.remove(LAUNCHER);
        assertEquals(Set.of(EXPLORER), processes.of("explorer", Set.of(), Set.of(EXPLORER)));
        assertEquals(Set.of(), processes.of("explorer", Set.of(), Set.of(EXPLORER, DISCORD_VOICE)));
        assertEquals(Set.of(), processes.of("explorer", Set.of(EXPLORER), Set.of(EXPLORER, DISCORD_VOICE)));
        assertEquals(Set.of(DISCORD), processes.of("discord", Set.of(), Set.of(EXPLORER, DISCORD_VOICE)));
    }

    @Test
    void neverHearsTheGame() {
        assertEquals(Set.of(), processes.of("explorer", Set.of(), Set.of(EXPLORER)));
        assertEquals(Set.of(), processes.of("javaw", Set.of(), Set.of(GAME)));
        // Another Minecraft is an app like any other.
        add(22, LAUNCHER, "javaw");
        assertEquals(Set.of(22), processes.of("javaw", Set.of(), Set.of(GAME, 22)));
        // The browser that the launcher was downloaded with, and which then started it.
        add(LAUNCHER, CHROME, "gooseify");
        assertEquals(Set.of(CHROME_SOUNDS), processes.of("chrome", Set.of(), Set.of(CHROME_SOUNDS)));
    }

    @Test
    void staysWithWhatItHears() {
        // A pause long enough for Windows to forget the app, and a new process that the first one covers.
        assertEquals(Set.of(CHROME), processes.of("chrome", Set.of(CHROME), Set.of()));
        assertEquals(Set.of(CHROME), processes.of("chrome", Set.of(CHROME), Set.of(CHROME_SOUNDS)));
        // One of its own processes is enough until another one plays.
        assertEquals(Set.of(DISCORD_VOICE), processes.of("discord", Set.of(DISCORD_VOICE), Set.of(DISCORD_VOICE)));
        assertEquals(Set.of(DISCORD), processes.of("discord", Set.of(DISCORD_VOICE), Set.of(DISCORD_VOICE, DISCORD_SOUNDS)));
        all.remove(CHROME);
        all.remove(CHROME_SOUNDS);
        assertEquals(Set.of(), processes.of("chrome", Set.of(CHROME), Set.of()));
        // Something else has the number now.
        add(CHROME, EXPLORER, "notepad");
        assertEquals(Set.of(), processes.of("chrome", Set.of(CHROME), Set.of()));
    }

    @Test
    void aYoungerProcessIsNoParent() {
        // Whoever started the launcher has ended, and Discord was given its number.
        add(LAUNCHER, DISCORD, "gooseify");
        started.put(LAUNCHER, 100L);
        started.put(DISCORD, 200L);
        assertEquals(Set.of(DISCORD), processes.of("discord", Set.of(), Set.of(DISCORD_VOICE)));
        started.put(DISCORD, 50L);
        assertEquals(Set.of(DISCORD_VOICE), processes.of("discord", Set.of(), Set.of(DISCORD_VOICE)));
    }

    @Test
    void endsWhereParentsGoRound() {
        add(60, 61, "loop");
        add(61, 60, "loop");
        assertEquals(1, processes.of("loop", Set.of(), Set.of(60)).size());
    }
}
