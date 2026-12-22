package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.living.ArmorStandEntity;
import org.lwjgl.opengl.Display;

/**
 * Draws less where it isn't missed. It only ever leaves things out. Signs, heads and item frames aren't here
 * because Argentum builds them into the terrain, where they can't be left out one by one.
 */
public final class Performance extends Module {
    private final Toggle background = toggle("background", "Slow down in the background", true).group("In the background").about("While you're in another window");
    private final Slider backgroundFps = slider("background-fps", "Frames a second", 30, 5, 60, 5).group("In the background").when(background::on);
    private final Toggle far = toggle("far", "Hide far away details", false).group("Far away");
    private final Slider distance = slider("distance", "Further than", 32, 16, 64, 4).unit(" blocks").group("Far away").when(far::on);
    private final Toggle stands = detail("stands", "Armour stands").about("Ones with a name on them always show");
    private final Toggle items = detail("items", "Dropped items");

    public Performance() {
        super("performance", "Performance", "Draws less to run faster", Icons.GAUGE, Category.UTILITY, true);
        keywords("fps boost lag limit unfocused entity culling distance");
    }

    private Toggle detail(String id, String name) {
        return toggle(id, name, true).group("Far away").when(far::on);
    }

    public int maxFps(int vanilla) {
        return active() && background.on() && !Display.isActive() ? Math.min(vanilla, backgroundFps.asInt()) : vanilla;
    }

    public boolean hides(Entity entity, double cameraX, double cameraY, double cameraZ) {
        if (!far.on() || !active()) return false;
        boolean detail = entity instanceof ItemEntity ? items.on()
                : entity instanceof ArmorStandEntity stand && stands.on() && !stand.isCustomNameVisible();
        return detail && isFar(entity.x - cameraX, entity.y - cameraY, entity.z - cameraZ);
    }

    private boolean isFar(double x, double y, double z) {
        double most = distance.get();
        return x * x + y * y + z * z > most * most;
    }
}
