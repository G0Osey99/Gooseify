package dev.gooseify.client.apps;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AppNameTest {
    @Test
    void idIsTheFileName() {
        assertEquals("discord", AppName.id("C:\\Users\\Goose\\AppData\\Local\\Discord\\app-1.0.9\\Discord.exe"));
        assertEquals("spotify", AppName.id("Spotify.EXE"));
        assertEquals("microsoft.media.player", AppName.id("Microsoft.Media.Player.exe"));
        assertEquals("odd", AppName.id("odd"));
    }

    @Test
    void takesWhatTheExeSays() {
        assertEquals("Google Chrome", AppName.of("C:\\chrome.exe", "Google Chrome"));
        assertEquals("VLC media player", AppName.of("C:\\vlc.exe", " VLC  media player\r\n"));
        assertEquals("Apple Music", AppName.of("C:\\AppleMusic.exe", "Apple Music®"));
        assertEquals("網易雲音樂", AppName.of("C:\\cloudmusic.exe", "網易雲音樂"));
    }

    @Test
    void goesByTheFileIfTheExeSaysNothingUseful() {
        assertEquals("Foobar2000", AppName.of("C:\\foobar2000.exe", null));
        assertEquals("VRChat", AppName.of("C:\\VRChat.exe", ""));
        assertEquals("My Music Player", AppName.of("C:\\my_music-player.exe", "   "));
        assertEquals("Signal", AppName.of("C:\\Signal.exe", "Electron"));
        assertEquals("Javaw", AppName.of("C:\\javaw.exe", "OpenJDK Platform binary"));
        assertEquals("Tidal", AppName.of("C:\\tidal.exe", "tidal.exe"));
        assertEquals("Game", AppName.of("C:\\game.exe", "1.0"));
        assertEquals("Talker", AppName.of("C:\\talker.exe", "A program that does so many things that its name takes a whole sentence"));
    }

    @Test
    void neverColoursTheMenu() {
        assertEquals("4Evil", AppName.of("C:\\evil.exe", "§4Evil"));
    }
}
