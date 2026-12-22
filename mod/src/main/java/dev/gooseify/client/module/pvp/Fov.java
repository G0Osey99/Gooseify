package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import net.minecraft.entity.living.attribute.EntityAttributes;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.Items;

public final class Fov extends Module {
    private final Toggle fixed = toggle("fixed", "Keep it still", true).about("Your view never widens or narrows by itself");
    private final Slider sprinting = keep("sprinting", "Sprinting", 50);
    private final Slider speed = keep("speed", "Speed and slowness", 0);
    private final Slider bow = keep("bow", "Drawing a bow", 100);
    private final Slider flying = keep("flying", "Flying", 100);

    public Fov() {
        super("fov", "FOV", "How much your view widens", Icons.SCAN_EYE, Category.VISUAL, false);
        keywords("field of view dynamic static");
    }

    private Slider keep(String id, String name, int initial) {
        return slider(id, name, initial, 0, 100, 5).unit("%").group("How much of each change to keep").when(() -> !fixed.on());
    }

    public float modifier(float vanilla, PlayerEntity player) {
        if (!active()) return vanilla;
        if (fixed.on()) return 1;
        float pull = 0;
        if (player.hasItemInUse() && player.getItemInUse().getItem() == Items.BOW) {
            pull = player.getRemainingItemUseDuration() / 20f;
            pull = pull > 1 ? 1 : pull * pull;
        }
        return FovMath.modifier(player.abilities.flying, player.isSprinting(), player.getAttribute(EntityAttributes.MOVEMENT_SPEED).get(),
                player.abilities.getWalkSpeed(), pull, part(sprinting), part(speed), part(bow), part(flying));
    }

    private static float part(Slider percent) {
        return percent.asFloat() / 100;
    }
}
