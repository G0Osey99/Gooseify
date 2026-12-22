package dev.gooseify.core.parse;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ChatKindTest {
    private static void is(ChatKind kind, String... lines) {
        for (String line : lines) assertEquals(kind, ChatKind.of(line), line);
    }

    @Test
    void knowsEachKind() {
        is(ChatKind.LOBBY_JOIN, "[MVP+] Goose joined the lobby!", " >>> [MVP++] Goose joined the lobby! <<<", "[MVP++] Goose slid into the lobby!");
        is(ChatKind.FRIEND_STATUS, "Friend > Goose joined.", "Friend > [VIP] Goose left.");
        is(ChatKind.GUILD_STATUS, "Guild > Goose joined.", "Guild > Goose left.");
        is(ChatKind.PARTY, "Party > [MVP+] Goose: hi", "Party > Goose: ");
        is(ChatKind.GUILD, "Guild > [VIP+] Goose [HONK]: hi", "Officer > Goose: hi");
        is(ChatKind.PRIVATE, "From [MVP+] Goose: hi", "To Goose: hi");
        is(ChatKind.ANNOUNCEMENT, "[WATCHDOG ANNOUNCEMENT]", "Watchdog has banned 4,211 players in the last 7 days.",
                "Staff have banned an additional 1,802 in the last 7 days.", "Blacklisted modifications are a bannable offense!");
        is(ChatKind.FIND, "\u2726 Goose found a Rare Mystery Box!", "[MVP+] Goose has found a \u2730\u2730\u2730 Mystery Box!");
    }

    @Test
    void leavesTheRestAlone() {
        is(ChatKind.OTHER, "", "[MVP+] Goose: joined the lobby!", "Goose: Friend > Al joined.", "Goose has joined (3/8)!", "Goose joined the party.",
                "Party Leader: [MVP+] Goose \u25cf", "Your Party > settings", "Goose was killed by Al. FINAL KILL!", "Goose: From Al: hi",
                "Goose: Blacklisted modifications are a bannable offense!", "From the depths of the sea", "Goose has invited you to join their party!");
    }
}
