package dev.gooseify.core.game;

import dev.gooseify.core.NoticeKind;
import dev.gooseify.core.stats.Hypixel;
import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.stats.Playing;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Lookups whose answer goes to chat once it arrives: /gs, party invites, someone saying your name. */
final class Lookups {
    private enum For { CARD, INVITER, LEADER, MENTION }

    private static final long GIVE_UP_MS = 20_000, TAG_WAIT_MS = 3000;

    private static final class Waiting {
        final String name, party; // party: whose party it is, if not the inviter's own
        final For what;
        final long since;
        long gotStats = -1; // when the stats came, while tag services are still answering

        Waiting(String name, For what, String party, long since) {
            this.name = name;
            this.what = what;
            this.party = party;
            this.since = since;
        }
    }

    private final Services services;
    private final Supplier<Playing> playing;
    private final Supplier<String> gameKey;
    private final List<Waiting> waiting = new ArrayList<>();

    Lookups(Services services, Supplier<Playing> playing, Supplier<String> gameKey) {
        this.services = services;
        this.playing = playing;
        this.gameKey = gameKey;
    }

    void card(String name) { add(name, For.CARD, ""); }

    void mention(String from) { add(from, For.MENTION, ""); }

    void invite(String from, String leader) {
        if (!services.settings().inviteStats()) return;
        add(from, For.INVITER, leader);
        if (!leader.isEmpty()) add(leader, For.LEADER, "");
    }

    void command(String name) {
        if (name.isEmpty()) services.out().print("Type /gs and a player's name for their stats");
        else card(name);
    }

    private void add(String name, For what, String party) {
        if (waiting.stream().anyMatch(w -> w.what == what && w.name.equalsIgnoreCase(name))) return; // on its way
        // A failure from before is worth another try when it's asked for by name.
        if (services.hypixel().get(name).state() == PlayerStats.State.ERROR) services.hypixel().retry(name);
        else services.hypixel().request(name, Hypixel.Priority.LOBBY);
        waiting.add(new Waiting(name, what, party, services.clock().millis()));
    }

    void tick() {
        waiting.removeIf(w -> {
            PlayerStats s = services.player(w.name);
            if (!ready(w, s)) {
                // Again if the service was down or the lobby changed.
                services.hypixel().request(w.name, Hypixel.Priority.LOBBY);
                return false;
            }
            answer(w, s);
            return true;
        });
    }

    private boolean ready(Waiting w, PlayerStats s) {
        long now = services.clock().millis();
        if (s.state() == PlayerStats.State.PENDING) return now - w.since > GIVE_UP_MS;
        if (s.state() != PlayerStats.State.OK || s.tagState().pending() == 0) return true;
        if (w.gotStats < 0) w.gotStats = now;
        return now - w.gotStats > TAG_WAIT_MS;
    }

    private void answer(Waiting w, PlayerStats s) {
        var settings = services.settings();
        switch (w.what) {
            case MENTION -> {
                // Their name is already on screen, so nothing to add means nothing to say.
                if (s.resolved()) services.out().print(Card.mentionLine(settings, s, playing.get()));
            }
            case CARD -> {
                int seen = s.state() == PlayerStats.State.NICKED ? 0
                        : services.encounters().timesBefore(s.name(), s.uuid(), gameKey.get());
                Card.lines(settings, s, playing.get(), seen).forEach(services.out()::print);
            }
            case INVITER, LEADER -> invited(w, s);
        }
    }

    private void invited(Waiting w, PlayerStats s) {
        var settings = services.settings();
        String what = w.what == For.LEADER ? "leads that party"
                : w.party.isEmpty() ? "invited you" : "invited you to " + w.party + "'s party";
        boolean meets = Card.meetsInviteMinimum(settings, s);
        services.out().print(Card.inviteLine(settings, s, what)
                + (w.what == For.INVITER && !meets ? "  \u00a78under your minimum" : ""));
        if (w.what == For.LEADER || !meets) return;
        boolean warned = s.tags().stream().anyMatch(t -> !t.info() && t.verified());
        services.out().notify(NoticeKind.INVITE, s.name() + " " + what, Card.plainAfterName(settings, s), warned ? 0xFF5555 : 0x55FFFF);
    }
}
