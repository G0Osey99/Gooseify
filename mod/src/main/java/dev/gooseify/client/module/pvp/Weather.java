package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Toggle;

public final class Weather extends Module {
    private final Toggle sound = toggle("sound", "Hide the sound too", true);
    private final Toggle sky = toggle("sky", "Clear sky", true).about("Rain doesn't make the sky darker");

    private boolean drawing;

    public Weather() {
        super("weather", "Weather", "Hides rain and snow", Icons.CLOUD_RAIN, Category.VISUAL, false);
        keywords("rain snow thunder storm");
    }

    /** Set while the world is drawn. Outside that, the game still needs to know that it rains. */
    public void drawing(boolean now) {
        drawing = now;
    }

    public boolean clearSky() {
        return drawing && active() && sky.on();
    }

    public boolean hidesRain() {
        return active();
    }

    /** Minecraft plays the rain with the splashes on the ground. */
    public boolean hidesSound() {
        return active() && sound.on();
    }
}
