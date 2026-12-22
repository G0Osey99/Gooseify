package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Colour;

public final class HitColour extends Module {
    private final Colour colour = colour("colour", "Colour", 0x80FF0000).about("Its opacity is how strong the flash is");

    public HitColour() {
        super("hit-colour", "Hit colour", "The flash when something's hit", Icons.DROPLET, Category.VISUAL, false);
        keywords("damage tint red color hurt");
    }

    /** Red, green, blue and strength, by the place Minecraft puts them in. */
    public float channel(int index, float vanilla) {
        if (!active()) return vanilla;
        return (colour.argb() >> (index == 3 ? 24 : 16 - index * 8) & 255) / 255f;
    }
}
