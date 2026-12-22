package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.game.inventory.InventoryMenuScreen;
import net.minecraft.entity.Entity;

public final class Nametags extends Module {
    private final Toggle own = toggle("own", "Show your own", true).about("In third person");
    private final Toggle shadow = toggle("shadow", "Text shadow", false);
    private final Slider background = slider("background", "Background", 25, 0, 100, 5).unit("%");

    public Nametags() {
        super("nametags", "Nametags", "Names above players", Icons.TAG, Category.VISUAL, false);
        keywords("name tag own f5 transparent");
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
