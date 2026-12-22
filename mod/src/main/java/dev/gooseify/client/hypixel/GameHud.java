package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.hud.Spots;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.core.game.Snapshot;
import dev.gooseify.core.parse.Generators.Generator;
import dev.gooseify.core.stats.GameMode;

/** A Bed Wars game at a glance: what comes next, when the generators drop, and your own count. */
final class GameHud extends PanelHud {
    private final Toggle events = toggle("events", "Next event", true).about("With the game's length");
    private final Toggle tally = toggle("tally", "Your kills, finals and beds", true);
    private final Toggle generators = toggle("generators", "Diamonds and emeralds", true).about("By the game's timetable, and exact near a generator. A ~ marks a guess");

    GameHud() {
        super("bedwars-game", "Bed Wars game", "Timers, events and kills", Icons.BED, true, Spots.game());
        keywords("diamond emerald timer generator event finals beds");
        styled();
    }

    @Override
    protected boolean build(Panel panel, Snapshot now, boolean sample) {
        if (now.place() != dev.gooseify.core.parse.Place.GAME || now.playing().mode() != GameMode.BEDWARS) return false;
        int text = style().text.argb(), soft = style().label.argb();
        boolean event = events.on() && !now.event().isEmpty(), diamond = shown(now.diamond()), emerald = shown(now.emerald());
        if (!event && !tally.on() && !diamond && !emerald) return false;
        panel.header(Icons.BED, "Game", events.on() && now.gameTime() >= 0 ? clock(now.gameTime()) : "");
        if (event) {
            Runs line = panel.line().add("Next", soft).add(now.event(), text, 8);
            if (now.eventIn() >= 0) line.add(clock(now.eventIn()), now.eventIn() <= 30 ? Theme.CAUTION : text, 8);
        }
        if (tally.on()) {
            panel.line().add("Kills", soft).add(String.valueOf(now.tally().kills()), text, 5)
                    .add("Finals", soft, 12).add(String.valueOf(now.tally().finals()), text, 5)
                    .add("Beds", soft, 12).add(String.valueOf(now.tally().beds()), text, 5);
        }
        if (diamond || emerald) {
            Panel.Grid grid = panel.grid(new Panel.Grid(18, false, false, false, true));
            if (diamond) generator(grid, "Diamond", 0xFF62E0E8, now.diamond());
            if (emerald) generator(grid, "Emerald", 0xFF4CD471, now.emerald());
        }
        return true;
    }

    private boolean shown(Generator g) {
        return generators.on() && (g.count() > 0 || g.estimated());
    }

    private void generator(Panel.Grid grid, String name, int colour, Generator g) {
        Runs when = g.seconds() < 0 ? null : g.estimated() ? Runs.of("~" + g.seconds() + "s", style().label.argb()) : Runs.of(g.seconds() + "s", style().text.argb());
        grid.row(Runs.of(name, colour), Runs.of(g.tier(), style().label.argb()), when);
    }
}
