package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import net.minecraft.client.render.platform.GlStateManager;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/** The list of players that shows while its key is held. */
public final class PlayerList extends Module {
    private record Ping(int right, int top, int ms) {
    }

    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);

    private final Slider size = slider("size", "Size", 100, 50, 150, 5).unit("%");
    private final Toggle header = toggle("header", "Text above the list", true);
    private final Toggle footer = toggle("footer", "Text under the list", true);
    private final Toggle numbers = toggle("ping", "Ping as a number", false).about("Instead of the bars");

    private final List<Ping> pings = new ArrayList<>();

    public PlayerList() {
        super("player-list", "Player list", "Size, header and footer", Icons.LIST, Category.VISUAL, false);
        keywords("tab ping header footer scale");
    }

    /**
     * Draws the list at its size, and the ping numbers over it. Speed mods draw the whole list in one go, so both are
     * done around it. list: draws it in the middle of the width it's given.
     */
    public void draw(int width, IntConsumer list) {
        if (!active()) {
            list.accept(width);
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
