package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hypixel.StatsEngine;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.Server;
import dev.gooseify.core.net.Discord;
import dev.gooseify.core.parse.Place;
import net.fabricmc.loader.api.FabricLoader;

/** What you're playing, on your Discord profile. Off to start with, since it tells other people something. */
public final class DiscordStatus extends Module {
    private static final int EVERY = 20;

    private final Toggle game = toggle("game", "Which Hypixel game", true).about("Without it, friends only see that you're on Hypixel");
    private final Toggle time = toggle("time", "Time played", true);

    private final long started = System.currentTimeMillis();
    private Discord discord;
    private int ticks;

    public DiscordStatus() {
        super("discord-status", "Discord status", "Shows friends what you're playing", Icons.GAMEPAD_2, Category.UTILITY, false);
        keywords("rich presence rpc activity profile");
    }

    /** Gooseify's name on Discord comes from an application there, whose id is in gradle.properties. "" until it has one. */
    static String application() {
        return FabricLoader.getInstance().getModContainer("gooseify").map(m -> m.getMetadata().getCustomValue("gooseify:discord"))
                .map(id -> id.getAsString()).orElse("");
    }

    /** Every tick, in the menus too, which module ticks aren't. */
    public void update() {
        if (!isOn()) {
            if (discord != null) discord.close();
            discord = null;
            ticks = 0;
        } else if (ticks++ % EVERY == 0) {
            if (discord == null) discord = new Discord(application());
            discord.show(status());
        }
    }

    private Discord.Status status() {
        long since = time.on() ? started : 0;
        if (mc.world == null) return new Discord.Status("In the menus", "", since);
        if (Server.onHypixel()) {
            String playing = game.on() ? playing() : "";
            return playing.isEmpty() ? new Discord.Status("On Hypixel", "", since) : new Discord.Status(playing, "On Hypixel", since);
        }
        // Never which server: a friend's address isn't ours to tell.
        return new Discord.Status(mc.isIntegratedServerRunning() ? "Single player" : "Multiplayer", "", since);
    }

    private static String playing() {
        if (!StatsEngine.running()) return "";
        var now = StatsEngine.snapshot();
        return now.place() == Place.GAME || now.place() == Place.PREGAME ? now.playing().title() : "";
    }
}
