package dev.gooseify.client;

import dev.gooseify.client.account.Accounts;
import dev.gooseify.client.config.Config;
import dev.gooseify.client.hypixel.StatsEngine;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.module.pvp.PvpMods;
import dev.gooseify.client.ui.HudEditor;
import dev.gooseify.client.ui.Menu;
import dev.gooseify.client.replay.Recorder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.ornithemc.osl.entrypoints.api.client.ClientModInitializer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class Gooseify implements ClientModInitializer {
    public static final Logger LOG = LogManager.getLogger("Gooseify");
    /** Where players get help. */
    public static final String DISCORD = "https://discord.gg/GMqtfcDnms";
    private static String version = "";

    @Override
    public void initClient() {
        version = FabricLoader.getInstance().getModContainer("gooseify").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");
        LOG.info("Gooseify {} is starting on Java {} ({})", version, Runtime.version(), System.getProperty("os.arch"));
    }

    public static String version() {
        return version;
    }

    /** Minecraft has finished starting: its options, textures and window exist. */
    public static void ready() {
        Config.load();
        StatsEngine.start();
        Accounts.start();
    }

    public static void tick() {
        Modules.tick();
        Menu.hint();
        StatsEngine.tick();
        Recorder.tick();
        PvpMods.DISCORD_STATUS.update();
        PvpMods.CUSTOM_SOUNDS.preview();
        Config.tick();
    }

    /** A key or mouse button went down with no screen open. */
    public static void keyPressed(int code) {
        if (Modules.GENERAL.menuKey.matches(code)) {
            Config.menuHints(0);
            Menu.open();
        }
        else if (Modules.GENERAL.editKey.matches(code)) Minecraft.getInstance().openScreen(new HudEditor(null));
        else Modules.keyPressed(code);
    }
}
