package dev.gooseify.client.replay;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OverheardTest {
    @Test
    void leavesOutWhatThePlayerNames() {
        var wanted = Overheard.Wanted.of(true, false, "chrome.exe, Discord ,, .exe");
        assertFalse(wanted.has("chrome", "Google Chrome"), "as the task manager calls it");
        assertFalse(wanted.has("discordptb", "Discord PTB"));
        assertTrue(wanted.has("spotify", "Spotify"));
        assertTrue(Overheard.Wanted.of(true, false, " , ").has("chrome", "Google Chrome"));
    }

    /** One says nothing about the other, and an app can't pass for the microphone. */
    @Test
    void theMicrophoneIsAskedForByItself() {
        assertFalse(Overheard.Wanted.of(true, false, "").has(Overheard.MICROPHONE, "Microphone"));
        var wanted = Overheard.Wanted.of(false, true, "microphone");
        assertTrue(wanted.has(Overheard.MICROPHONE, "Microphone"));
        assertFalse(wanted.has("microphone", "Microphone"));
        assertFalse(wanted.has("spotify", "Spotify"));
    }
}
