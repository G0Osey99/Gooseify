package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Toggle;

import java.util.List;

/** Lets the wheel move an item's description that's too long for the screen. */
public final class Tooltips extends Module {
    private static final int STEP = 20, MARGIN = 6;
    private static final long GONE_MS = 250;

    private final Toggle top = toggle("top", "Start at the top", true).about("Minecraft shows the end of a long one");

    private String name = "";
    private int scroll, range;
    private long drawnAt;

    public Tooltips() {
        super("tooltips", "Scrollable tooltips", "Scroll long item text", Icons.SCROLL_TEXT, Category.UTILITY, true);
        keywords("tooltip lore description wheel item");
    }

    /** How far to move this description, which Minecraft would draw next to the mouse. 0 for one that fits. */
    public int offset(List<String> lines, int mouseY, int screenHeight) {
        if (!active()) return 0;
        int height = lines.size() == 1 ? 8 : 10 + (lines.size() - 1) * 10;
        range = height + MARGIN * 2 - screenHeight;
        if (range <= 0) {
            name = "";
            return 0;
        }
        long now = System.currentTimeMillis();
        // By the name alone, since the lines below it can count down.
        if (!lines.getFirst().equals(name) || now - drawnAt > GONE_MS) {
            name = lines.getFirst();
            scroll = top.on() ? 0 : range;
        }
        drawnAt = now;
        scroll = Math.clamp(scroll, 0, range);
        int vanilla = Math.min(mouseY - 12, screenHeight - height - MARGIN);
        return MARGIN - scroll - vanilla;
    }

    /** wheel: up is above 0. */
    public void scrolled(int wheel) {
        // Only while one is on the screen.
        if (wheel == 0 || name.isEmpty() || !active() || System.currentTimeMillis() - drawnAt > GONE_MS) return;
        scroll = Math.clamp(scroll - Integer.signum(wheel) * STEP, 0, range);
    }
}
