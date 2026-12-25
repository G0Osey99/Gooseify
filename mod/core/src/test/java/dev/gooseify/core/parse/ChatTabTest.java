package dev.gooseify.core.parse;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChatTabTest {
    /** The tabs besides "All" that a line is in. */
    private static List<ChatTab> tabs(String line) {
        return Arrays.stream(ChatTab.values()).filter(tab -> tab != ChatTab.ALL && tab.has(line)).toList();
    }

    @Test
    void everyLineIsInItsOwnTab() {
        for (String line : List.of("Party > [MVP+] Goose: hi", "Party > Goose: see: this", "[MVP+] Al joined the party.", "You are not in a party right now.",
                "[VIP] Al has invited you to join their party!\nYou have 60 seconds to accept. Click here to join!", "Party Members (3)",
                "Party Leader: [MVP+] Goose \u25cf", "You'll be partying with: Bob, [VIP] Cat")) {
            assertEquals(List.of(ChatTab.PARTY), tabs(line), line);
        }
        for (String line : List.of("Guild > [MVP+] Goose [GM]: hi", "Officer > Goose: hi", "Guild > Goose joined.")) assertEquals(List.of(ChatTab.GUILD), tabs(line), line);
        for (String line : List.of("From [MVP+] Goose: hi", "To Goose: want to party?")) assertEquals(List.of(ChatTab.PRIVATE), tabs(line), line);
        for (String line : List.of("", "[MVP+] Goose: join my party", "[VIP] Goose: From Al: hi", "Bob was killed by Goose.", "Party of 3 joined (8/16)",
                "Friend > Goose joined.", "Possible party of 2 joined (4/16)")) {
            assertEquals(List.of(), tabs(line), line);
        }
    }

    @Test
    void whatWePutInFrontChangesNothing() {
        assertEquals(List.of(ChatTab.PARTY), tabs("[21:04] [3.2] Party > [MVP+] Goose: hi (x3)"));
        assertEquals(List.of(ChatTab.PRIVATE), tabs("[9:04 PM] From [MVP+] Goose: hi"));
        assertEquals(List.of(), tabs("[21:04] [3.2] [MVP+] Goose: hi"));
    }
}
