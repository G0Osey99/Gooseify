package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import net.minecraft.client.render.platform.GlStateManager;

public final class ItemDrops extends Module {
    private final Slider size = slider("size", "Size", 100, 50, 200, 10).unit("%");
    private final Toggle flat = toggle("flat", "Flat items face you", true).about("As older versions did with Fast graphics. Blocks still turn");
    private final Toggle spin = toggle("spin", "Turn around", true);
    private final Toggle bob = toggle("bob", "Float up and down", true);

    public ItemDrops() {
        super("item-drops", "Item drops", "Items on the ground", Icons.PACKAGE, Category.VISUAL, false);
        keywords("dropped 2d 3d scale ground");
    }

    /** After Minecraft has moved to the item's middle, this far above the ground at its usual size. */
    public void scale(float halfHeight) {
        if (!active()) return;
        float s = size.asFloat() / 100;
        if (s == 1) return;
        GlStateManager.translatef(0, halfHeight * (s - 1), 0);
        GlStateManager.scalef(s, s, s);
    }

    public float turn(float vanilla, boolean solid) {
        if (!active()) return vanilla;
        if (flat.on() && !solid) return 180 - mc.getEntityRenderDispatcher().cameraYaw;
        return spin.on() ? vanilla : 0;
    }

    public float bob(float vanilla) {
        return active() && !bob.on() ? 0 : vanilla;
    }
}
