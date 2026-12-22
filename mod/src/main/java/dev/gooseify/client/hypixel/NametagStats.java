package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.core.parse.Place;

import java.util.HashMap;
import java.util.Map;

/** A line of stats over a player's name. It shows only where Minecraft shows the name. */
public final class NametagStats extends Module {
    public enum Show {
        BOTH("Level and ratio"), LEVEL("Level"), RATIO("Ratio");

        private final String label;

        Show(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final Choice<Show> show = choice("show", "Show", Show.BOTH).about("The ratio is FKDR in Bed Wars, KDR in SkyWars and wins to losses in Duels");
    private final Toggle hubs = toggle("hubs", "In hubs too", false).about("Only for players already looked up");
    private final Toggle own = toggle("own", "Over yourself", false).about("Needs Show your own in Nametags");

    private final Map<String, String> lines = new HashMap<>();
    private int ticks;

    NametagStats() {
        super("nametag-stats", "Stats above heads", "Level and ratio over names", Icons.TAG, Category.HYPIXEL, true);
        keywords("nametag level head fkdr stars levelhead");
    }

    @Override
    public void tick() {
        if (++ticks % 10 == 0) lines.clear();  // stats arrive while you play
    }

    /** What to write over this player, or "". Asked for every frame. */
    public String line(String name) {
        if (!active() || !StatsEngine.running()) return "";
        Place place = StatsEngine.snapshot().place();
        if (place != Place.GAME && place != Place.PREGAME && !hubs.on()) return "";
        if (!own.on() && name.equals(mc.getSession().getUsername())) return "";
        return lines.computeIfAbsent(name, n -> StatsEngine.core().overName(n, !show.is(Show.RATIO), !show.is(Show.LEVEL)));
    }
}
