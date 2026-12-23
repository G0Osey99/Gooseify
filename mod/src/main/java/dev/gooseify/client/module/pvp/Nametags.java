package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hypixel.StatsEngine;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.core.parse.Place;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.game.inventory.InventoryMenuScreen;
import net.minecraft.entity.Entity;

import java.util.HashMap;
import java.util.Map;

/** Names over players, and a line of stats above them on Hypixel. It shows only where Minecraft shows the name. */
public final class Nametags extends Module {
    private enum Stats {
        NONE("Nothing"), BOTH("Level and ratio"), LEVEL("Level"), RATIO("Ratio");

        private final String label;

        Stats(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final Toggle own = toggle("own", "Show your own", false).about("In third person");
    private final Toggle shadow = toggle("shadow", "Text shadow", false);
    private final Slider background = slider("background", "Background", 25, 0, 100, 5).unit("%");
    private final Choice<Stats> stats = choice("stats", "Above names", Stats.BOTH).group("Stats on Hypixel")
            .about("The ratio is FKDR in Bed Wars, KDR in SkyWars and wins to losses in Duels");
    private final Toggle hubs = toggle("stats-hubs", "In hubs too", false).group("Stats on Hypixel").when(() -> !stats.is(Stats.NONE))
            .about("Only for players already looked up");
    private final Toggle ownStats = toggle("stats-own", "Over yourself", false).group("Stats on Hypixel").when(() -> !stats.is(Stats.NONE) && own.on());

    private final Map<String, String> lines = new HashMap<>();
    private int ticks;

    public Nametags() {
        super("nametags", "Nametags", "Names and stats above players", Icons.TAG, Category.VISUAL, true);
        keywords("name tag own f5 transparent stats level head fkdr stars levelhead hypixel");
    }

    @Override
    public void tick() {
        if (++ticks % 10 == 0) lines.clear();  // stats arrive while you play
    }

    /** The stats to write over this player, or "". Asked for every frame. */
    public String line(String name) {
        if (!active() || stats.is(Stats.NONE) || !StatsEngine.running()) return "";
        Place place = StatsEngine.snapshot().place();
        if (place != Place.GAME && place != Place.PREGAME && !hubs.on()) return "";
        if (!ownStats.on() && name.equals(mc.getSession().getUsername())) return "";
        return lines.computeIfAbsent(name, n -> StatsEngine.core().overName(n, !stats.is(Stats.RATIO), !stats.is(Stats.LEVEL)));
    }

    /** Not over the player in the inventory, which is drawn the same way. */
    public boolean showsOwn(Entity entity) {
        return active() && own.on() && entity == mc.player && mc.options.perspective > 0 && Minecraft.isDisplayGui()
                && !entity.isInvisible() && !(mc.screen instanceof InventoryMenuScreen);
    }

    public boolean shadow() {
        return active() && shadow.on();
    }

    public float background(float vanilla) {
        return active() ? background.asFloat() / 100 : vanilla;
    }
}
