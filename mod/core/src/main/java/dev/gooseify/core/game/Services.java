package dev.gooseify.core.game;

import dev.gooseify.core.Clock;
import dev.gooseify.core.Outbox;
import dev.gooseify.core.Settings;
import dev.gooseify.core.data.Encounters;
import dev.gooseify.core.data.Notes;
import dev.gooseify.core.data.Session;
import dev.gooseify.core.stats.Hypixel;
import dev.gooseify.core.stats.PlayerStats;
import java.util.function.Supplier;

/** What the game logic works with. */
record Services(Clock clock, Supplier<Settings> settingsSupplier, Outbox out, Hypixel hypixel, Session session, Notes notes,
        Encounters encounters) {
    Settings settings() { return settingsSupplier.get(); }

    /** A player's stats with your note on them. */
    PlayerStats player(String name) { return notes.tagged(hypixel.get(name)); }
}
