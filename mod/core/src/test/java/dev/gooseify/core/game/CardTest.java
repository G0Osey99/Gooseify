package dev.gooseify.core.game;

import static org.junit.jupiter.api.Assertions.*;

import dev.gooseify.core.Settings;
import dev.gooseify.core.data.Note;
import dev.gooseify.core.stats.BedwarsRecord;
import dev.gooseify.core.stats.Duels;
import dev.gooseify.core.stats.GameMode;
import dev.gooseify.core.stats.GameRecord;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.stats.Playing;
import dev.gooseify.core.stats.SkyWars;
import dev.gooseify.core.stats.Tag;
import dev.gooseify.core.util.Text;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CardTest {
    private static final Settings SETTINGS = Settings.builder().build();

    private static PlayerStats ace(List<Tag> tags, BedwarsRecord doubles, PlayerStats.State state, String error) {
        var types = new ArrayList<>(Duels.NONE.types());
        types.set(0, new GameRecord(60, 30, 100, 50, -1, 12));
        var modes = new ArrayList<>(PlayerStats.blank("x", state).modes());
        modes.set(2, doubles);
        var overall = new BedwarsRecord(51200, 3920, 9640, 2210, 0, 0, -1);
        return new PlayerStats("Ace", "", "", state, error, false, true, 1184.7, overall, modes, SkyWars.NONE, new Duels(types),
                PlayerStats.Extras.NONE, new PlayerStats.TagState(tags, 0, 0, 0), 0);
    }

    private static Tag sniper(String reason) {
        return new Tag("Xadia", "S", "Sniper", reason, 0xFFAA00, false, false, "", "");
    }

    private static PlayerStats ace(Tag... tags) {
        return ace(List.of(tags), BedwarsRecord.NONE, PlayerStats.State.OK, "");
    }

    private static String text(PlayerStats s, Playing now, int seen) {
        return String.join("", Card.lines(SETTINGS, s, now, seen).stream().map(l -> Text.stripColors(l) + "|").toList());
    }

    @Test
    void theCard() {
        var s = ace(sniper("queues"));
        assertEquals("Ace in Bed Wars|[1184\u272a]  FKDR 13.06  WLR 4.36|Finals 51,200  Wins 9,640  BBLR 0.00  WS ?|"
                + "Sniper from Xadia (unverified) - queues|Played together 1 time before|", text(s, Playing.OVERALL, 1));
        assertTrue(text(s, new Playing(GameMode.DUELS, 0, 0), 0).contains("WLR 2.00  KDR 2.00|Wins 60  Kills 100  WS ?  Best 12|"));
        String hover = Text.stripColors(Card.hover(SETTINGS, s, Playing.OVERALL));
        assertTrue(hover.startsWith("Ace in Bed Wars\n[1184") && hover.contains("\nSniper from Xadia (unverified) - queues"));
        var doubles = ace(List.of(sniper("")), new BedwarsRecord(30, 10, 8, 4, 2, 1, -1), PlayerStats.State.OK, "");
        String card = text(doubles, new Playing(GameMode.BEDWARS, 0, 2), 0);
        assertTrue(card.startsWith("Ace in Bed Wars Doubles|"));
        assertTrue(card.contains("FKDR 3.00  WLR 2.00|Finals 30  Wins 8  BBLR 2.00"), card);
        assertTrue(text(ace(sniper("two\nlines \ud83d\ude00!")), Playing.OVERALL, 0).contains("- two lines ?!|"));
    }

    @Test
    void invitesCarryYourNoteButNotOthersReasons() {
        var s = ace(Note.of("Ace", Note.Mark.NONE, "guild mate").asTag(), sniper("two"));
        String invite = Text.stripColors(Card.inviteLine(SETTINGS, s, "invited you"));
        assertTrue(invite.contains("Your note (guild mate)  Sniper (unverified)"), invite);
        assertFalse(invite.contains("two"));
    }

    @Test
    void failures() {
        var failed = ace(List.of(), BedwarsRecord.NONE, PlayerStats.State.ERROR, "Hypixel is down");
        assertTrue(text(failed, Playing.OVERALL, 0).startsWith("Ace couldn't be looked up (Hypixel is down)|"));
    }
}
