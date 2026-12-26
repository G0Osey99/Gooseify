package dev.gooseify.client.replay;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Levels;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;

/** How the player left the viewer, for the next replay. It's the same in every profile, and in no list of mods. */
public final class Viewing extends Module {
    /** 0 is the game's own. */
    public final Slider fov = slider("fov", "Field of view", 0, 0, 110, 1);
    public final Slider speed = slider("speed", "Flying speed", 12, 1, 200, 0.1);
    public final Toggle names = toggle("names", "Names over players", true), chat = toggle("chat", "Chat", true), gui = toggle("gui", "Scoreboard, titles and chat", true);

    /** Of the apps in a replay, by their ids. {@link #GAME} is the game's own, and no app can be called that. */
    public final Levels sound = add(new Levels("sound", "Sound"));
    public static final String GAME = ":game";

    Viewing() {
        super("viewing", "Watching replays", "", Icons.CLAPPERBOARD, Category.UTILITY, true);
    }
}
