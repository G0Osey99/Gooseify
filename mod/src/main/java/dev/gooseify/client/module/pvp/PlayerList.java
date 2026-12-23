package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hypixel.StatsList;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Picks;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.core.stats.GameMode;
import net.minecraft.client.gui.overlay.PlayerTabOverlay;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

/** The list of players that shows while its key is held. */
public final class PlayerList extends Module {
    private enum Look {
        GOOSEIFY("Gooseify's"), STATS("Minecraft's, with stats"), PLAIN("Minecraft's");

        private final String label;

        Look(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private record Ping(int right, int top, int ms) {
    }

    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);

    private final Choice<Look> look = choice("look", "List", Look.GOOSEIFY)
            .about("Gooseify's is a table with a column for each stat. Stats show on Hypixel");
    private final Slider size = slider("size", "Size", 100, 50, 150, 5).unit("%");
    private final Toggle header = toggle("header", "Text above the list", true);
    private final Toggle footer = toggle("footer", "Text under the list", true);
    private final Toggle numbers = toggle("ping", "Ping as a number", false).about("Instead of the bars").when(() -> !look.is(Look.GOOSEIFY));
    private final Map<GameMode, Picks> columns = new EnumMap<>(GameMode.class);

    private final List<Ping> pings = new ArrayList<>();

    public PlayerList() {
        super("player-list", "Player list", "Stats, size, header and footer", Icons.LIST, Category.VISUAL, true);
        keywords("tab ping header footer scale stats fkdr stars overlay columns hypixel");
        for (GameMode mode : GameMode.values()) {
            columns.put(mode, add(StatsList.columns(mode).group("Columns").when(() -> look.is(Look.GOOSEIFY))));
        }
    }

    /**
     * Draws the list at its size, and the ping numbers over it. Speed mods draw the whole list in one go, so both are
     * done around it. list: draws it in the middle of the width it's given.
     */
    public void draw(PlayerTabOverlay overlay, int width, ScoreboardObjective score, IntConsumer list) {
        if (!active()) {
            list.accept(width);
            return;
        }
        if (look.is(Look.GOOSEIFY)) {
            StatsList.draw(overlay, score, size.asFloat() / 100, header.on(), footer.on(), columns);
            return;
        }
        float scale = size.asFloat() / 100;
        GlStateManager.pushMatrix();
        GlStateManager.scalef(scale, scale, 1);
        // Argentum puts matrix changes off until something is drawn the usual way, or reads them.
        GlStateManager.getFloat(GL11.GL_MODELVIEW_MATRIX, MATRIX);
        list.accept(Math.round(width / scale));
        if (!pings.isEmpty()) {
            // At half the size, so three digits fit where the bars were.
            GlStateManager.scalef(0.5f, 0.5f, 1);
            for (Ping ping : pings) {
                String text = ping.ms < 0 ? "?" : Integer.toString(Math.min(ping.ms, 9999));
                mc.textRenderer.drawWithShadow(text, ping.right * 2 - mc.textRenderer.getWidth(text), ping.top * 2 + 4, colour(ping.ms));
            }
            pings.clear();
        }
        GlStateManager.popMatrix();
    }

    /** Whether stats go beside the names in Minecraft's own list. */
    public boolean addsStats() {
        return active() && look.is(Look.STATS);
    }

    /** While Gooseify's list is up: it says all the player table does, and would lie half over it. */
    public boolean coversTable() {
        return active() && look.is(Look.GOOSEIFY) && mc.options.playerListKey.isPressed();
    }

    /** True if a number goes where the bars would. */
    public boolean takesPing(int right, int top, int ms) {
        if (!active() || !numbers.on()) return false;
        pings.add(new Ping(right, top, ms));
        return true;
    }

    public boolean hidesHeader() {
        return active() && !header.on();
    }

    public boolean hidesFooter() {
        return active() && !footer.on();
    }

    /** As the bars have it: green up to 150 ms, red from 300. */
    private static int colour(int ping) {
        return ping < 0 ? 0xAAAAAA : ping < 80 ? 0x55FF55 : ping < 150 ? 0xA5E65A : ping < 300 ? 0xFFFF55 : 0xFF5555;
    }
}
