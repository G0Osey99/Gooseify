package dev.gooseify.core.game;

import static org.junit.jupiter.api.Assertions.*;

import dev.gooseify.core.TestKit;
import dev.gooseify.core.data.Note;
import dev.gooseify.core.net.Http;
import dev.gooseify.core.parse.Place;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LookupTest {
    @TempDir Path folder;
    private Harness h;

    @BeforeEach
    void start() {
        h = new Harness(folder);
    }

    private List<String> printed(long ms) {
        h.pass(ms);
        var out = h.did.stream().filter(d -> d.startsWith("print ")).map(d -> d.substring(6)).toList();
        h.did.clear();
        return out;
    }

    private long notified() { return h.did.stream().filter(d -> d.startsWith("notify")).count(); }

    @Test
    void theCommand() {
        assertTrue(h.core.command("/gs"));
        assertEquals(List.of("Type /gs and a player's name for their stats"), printed(100));
        assertFalse(h.core.command("/gsmith x"));
        h.core.command("/gs Asked");
        h.core.command("/gs asked");
        var card = printed(500);
        assertEquals("Asked in Bed Wars", card.get(0));
        assertEquals(1, card.stream().filter("Asked in Bed Wars"::equals).count());
    }

    @Test
    void aFailureIsTriedAgainWhenAsked() {
        h.http.answer = r -> r.url().contains("mojang") ? TestKit.api(r) : Http.Response.of(404, "");
        h.core.command("/gs Broken");
        var failed = printed(500);
        assertEquals(1, failed.size());
        assertTrue(failed.get(0).startsWith("Broken couldn't"));
        h.http.answer = TestKit::api;
        h.core.command("/gs Broken");
        assertTrue(printed(500).size() >= 3);
    }

    private List<String> invite(String from, String leader) {
        String theirs = leader.isEmpty() ? "their" : leader + "'s";
        h.core.chat(from + " has invited you to join " + theirs + " party!", ++h.tick);
        h.pass(500);
        return h.did.stream().filter(d -> d.startsWith("print ")).map(d -> d.substring(6)).toList();
    }

    @Test
    void partyInvites() {
        var line = invite("Asked", "");
        assertEquals(1, line.size());
        assertTrue(line.get(0).startsWith("Asked invited you  [0") && line.get(0).contains("FKDR 10.00"), line.get(0));
        assertTrue(h.did.stream().anyMatch(d -> d.startsWith("notify Asked invited you|[0")), h.did.toString());
        h.did.clear();
        h.clock.advance(5000);
        h.settings.set(b -> b.inviteMinFkdr(10));
        invite("Asked", "");
        assertEquals(1, notified());
        h.did.clear();
        h.clock.advance(5000);
        h.settings.set(b -> b.inviteMinStars(100));
        line = invite("Asked", "Host");
        assertEquals(2, line.size());
        assertEquals(0, notified());
        assertEquals(1, line.stream().filter(l -> l.contains("under your minimum")).count());
        assertEquals(1, line.stream().filter(l -> l.startsWith("Host leads that party")).count());
        h.did.clear();
        h.settings.set(b -> b.inviteStats(false));
        assertTrue(invite("Asked", "").isEmpty());
    }

    @Test
    void chatTagsAndTabNames() {
        h.go("mini1A", Place.GAME, "m1A");
        String sender = h.core.chatTagSender("[VIP] Bob: hi").orElseThrow();
        h.pass(200);
        assertEquals("[10.00] ", dev.gooseify.core.util.Text.stripColors(h.core.chatTag(sender).orElseThrow().prefix()));
        assertTrue(h.core.tabName("Bob", "\u00a7cBob").orElseThrow().contains("10.00"));
        assertTrue(h.core.tabName("Stranger", "Stranger").isEmpty());
        h.go("mini1B", Place.PREGAME, "m1B");
        assertTrue(h.core.chatTagSender("[VIP] Cat: hi").isEmpty()); // scrambled
        assertTrue(h.core.chatTagSender("Party > [VIP] Cat: hi").isPresent());
        h.go("lobby1", Place.HUB, "L1");
        assertTrue(h.core.chatTagSender("[VIP] Dee: hi").isEmpty()); // would cost a request
        assertTrue(h.core.chatTagSender("[VIP] Bob: hi").isPresent()); // already known
    }

    @Test
    void taggedPlayersAreAnnouncedOnce() {
        h.core.notes().set(Note.of("Foe", Note.Mark.AVOID, "camps"));
        h.go("mini1A", Place.GAME, "m1A");
        h.say("ONLINE: Goose, Foe");
        h.pass(3000);
        assertEquals(1, h.did.stream().filter(d -> d.startsWith("notify Foe is tagged|You: ") && d.endsWith("(camps)")).count(),
                h.did.toString());
        var rows = h.core.snapshot().players();
        assertEquals(2, rows.size());
        assertEquals(1, h.core.snapshot().summary().tagged() + 0 * rows.size());
    }

    @Test
    void sessionCountsLiveFromChat() {
        h.settings.set(b -> b.sessionStats(true));
        h.go("mini1A", Place.PREGAME, "m1A");
        h.pass(200);
        assertTrue(h.core.snapshot().session().ready(), h.core.snapshot().session().status());
        h.place(Place.GAME, "m1A");
        h.say(Harness.START);
        h.say("Bob was killed by Goose. FINAL KILL!");
        h.say("Goose2 was killed by Bob. FINAL KILL!");
        h.say("[VIP] Bob: Goose was killed by Bob. FINAL KILL!");
        h.say("BED DESTRUCTION > Red Bed was iced by Goose!");
        h.pass(100);
        var delta = h.core.snapshot().session().delta();
        assertTrue(delta.overall().finals() == 1 && delta.overall().finalDeaths() == 0 && delta.overall().beds() == 1);
        h.say("Goose's heart was pierced by Bob. FINAL KILL!");
        h.pass(100);
        assertEquals(1, h.core.snapshot().session().delta().overall().finalDeaths());
    }

    @Test
    void closingSaves() {
        h.core.notes().set(Note.of("Foe", Note.Mark.AVOID, "x"));
        h.go("mini1A", Place.GAME, "m1A");
        h.say("ONLINE: Goose, Bob");
        h.pass(1500);
        h.core.close();
        var again = new Harness(folder);
        assertEquals(1, again.core.notes().count());
        assertEquals(1, again.core.encounters().count());
    }
}
