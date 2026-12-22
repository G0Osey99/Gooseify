package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import net.minecraft.entity.particle.ParticleType;

/** More or fewer of the particles Minecraft already makes. It never makes any for a hit that wasn't one. */
public final class Particles extends Module {
    private final Slider criticals = slider("criticals", "Critical hits", 2, 0, 10, 1).unit("x").group("How many");
    private final Slider sharpness = slider("sharpness", "Enchanted hits", 2, 0, 10, 1).unit("x").group("How many").about("Sharpness, Smite and so on");
    private final Slider criticalSize = slider("critical-size", "Critical hits", 100, 50, 300, 10).unit("%").group("Size");
    private final Slider sharpnessSize = slider("sharpness-size", "Enchanted hits", 100, 50, 300, 10).unit("%").group("Size");
    private final Toggle blocks = toggle("blocks", "Breaking blocks", true).group("Show");
    private final Toggle potions = toggle("potions", "Your own potion bubbles", true).group("Show").about("Other players' always show");

    public Particles() {
        super("particles", "Particles", "More on hits, fewer on you", Icons.SPARKLES, Category.VISUAL, false);
        keywords("crit critical sharpness multiplier potion block break");
    }

    /** How many to make, where Minecraft makes this many. */
    public int count(int vanilla, ParticleType type) {
        if (type == ParticleType.CRIT && active()) return vanilla * criticals.asInt();
        if (type == ParticleType.CRIT_MAGIC && active()) return vanilla * sharpness.asInt();
        return vanilla;
    }

    /** By the number Minecraft gives particle types. */
    public float size(int type) {
        if (type == ParticleType.CRIT.getId() && active()) return criticalSize.asFloat() / 100;
        if (type == ParticleType.CRIT_MAGIC.getId() && active()) return sharpnessSize.asFloat() / 100;
        return 1;
    }

    public boolean hidesBlocks() {
        return active() && !blocks.on();
    }

    public boolean hidesOwnPotions() {
        return active() && !potions.on();
    }
}
