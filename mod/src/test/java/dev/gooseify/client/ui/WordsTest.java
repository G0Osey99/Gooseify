package dev.gooseify.client.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WordsTest {
    @Test
    void namesReadLikeOurOwn() {
        assertEquals("Use faster end portals", Words.sentenceCase("Use Faster End Portals"));
        assertEquals("Use VSync", Words.sentenceCase("Use VSync"));
        assertEquals("OpenGL error checks", Words.sentenceCase("OpenGL Error Checks"));
        assertEquals("Right-click emulation", Words.sentenceCase("Right-Click Emulation"));
        assertEquals("Hide Realms button", Words.sentenceCase("Hide Realms Button"));
        assertEquals("CPU render-ahead limit", Words.sentenceCase("CPU Render-Ahead Limit"));
    }

    @Test
    void aSettingIsDescribedInOneSentence() {
        assertEquals("Smooths edges", Words.firstSentence("Smooths edges."));
        assertEquals("Smooths edges", Words.firstSentence("Smooths edges. This costs frames."));
        assertEquals("Width of 2.5 pixels", Words.firstSentence("Width of 2.5 pixels"));
        assertEquals("", Words.firstSentence(""));
    }

    @Test
    void aMissingWordIsMadeFromItsKey() {
        assertEquals("Off", Words.fromKey("argentum.options.value.off"));
        assertEquals("Shadows only", Words.fromKey("argentum.options.value.shadows_only"));
    }

    @Test
    void minecraftsLabelsBecomeOurs() {
        assertEquals("Music & sounds", Words.label("Music & Sounds...", true));
        assertEquals("Off", Words.label("OFF", true));
        assertEquals("On", Words.label("ON", true));
        assertEquals("Amplified", Words.label("AMPLIFIED", true));
        assertEquals("LAN world", Words.label("LAN World", true));
        assertEquals("FOV", Words.label("FOV", true));
        assertEquals("Musik & Ger\u00e4usche", Words.label("Musik & Ger\u00e4usche ...", false));
    }

    @Test
    void aNewSentenceKeepsItsCapital() {
        assertEquals("Are you sure? This can't be undone.", Words.sentenceCase("Are You Sure? This Can't Be Undone."));
        assertEquals("On a rail", Words.sentenceCase("On A Rail"));
        assertEquals("Buttons/keys", Words.sentenceCase("Buttons/Keys"));
    }

    @Test
    void aFailedConnectionIsSaidInPlainWords() {
        assertEquals("The server isn't running, or its address is wrong",
                Words.failure("io.netty.channel.AbstractChannel$AnnotatedConnectException: Connection refused: no further information: ", true));
        assertEquals("There's no server at this address", Words.failure("Unknown host", true));
        assertEquals("The server didn't answer in time", Words.failure("java.net.ConnectException: Connection timed out: no further information", true));
        assertEquals("Connection refused", Words.failure("java.net.ConnectException: Connection refused", false));
        assertEquals("Internal Exception: Connection reset", Words.failure("Internal Exception: java.io.IOException: Connection reset", true));
        assertEquals("You have been idle for too long!", Words.failure("You have been idle for too long!", true));
    }
}
