package dev.gooseify.client.ui;

import dev.gooseify.client.module.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.game.ConfirmChatLinkScreen;
import net.minecraft.client.gui.screen.game.DeathScreen;
import net.minecraft.client.gui.screen.menu.AchievementsScreen;
import net.minecraft.client.gui.screen.menu.GameMenuScreen;
import net.minecraft.client.gui.screen.menu.StatsScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.DisconnectedScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.menu.options.ChatOptionsScreen;
import net.minecraft.client.gui.screen.menu.options.ControlsOptionsScreen;
import net.minecraft.client.gui.screen.menu.options.LanguageOptionsScreen;
import net.minecraft.client.gui.screen.menu.options.OptionsScreen;
import net.minecraft.client.gui.screen.menu.options.SkinCustomizationScreen;
import net.minecraft.client.gui.screen.menu.options.SnooperScreen;
import net.minecraft.client.gui.screen.menu.options.SoundsScreen;
import net.minecraft.client.gui.screen.menu.resourcepacks.ResourcePacksScreen;
import net.minecraft.client.gui.screen.menu.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.menu.world.SelectWorldScreen;

import java.util.Map;

/**
 * Our screens in place of Minecraft's, whatever opens them. Only for exactly Minecraft's own: one that a mod made from
 * it has something on it that ours doesn't.
 */
public final class Screens {
    private static final Map<Class<?>, OptionsWindow.Tab> OPTIONS = Map.of(
            SnooperScreen.class, OptionsWindow.Tab.GAME,
            SoundsScreen.class, OptionsWindow.Tab.SOUNDS,
            ControlsOptionsScreen.class, OptionsWindow.Tab.CONTROLS,
            ChatOptionsScreen.class, OptionsWindow.Tab.CHAT,
            SkinCustomizationScreen.class, OptionsWindow.Tab.SKIN,
            LanguageOptionsScreen.class, OptionsWindow.Tab.LANGUAGE,
            ResourcePacksScreen.class, OptionsWindow.Tab.PACKS);

    private Screens() {
    }

    public static Screen inPlaceOf(Screen screen) {
        if (screen instanceof NewWorldScreen.Carrier carrier) return carrier.delivered();
        if (!Modules.GENERAL.cleanMenus.on()) return screen;
        Minecraft minecraft = Minecraft.getInstance();
        Screen back = minecraft.screen;
        boolean playing = minecraft.world != null && minecraft.player != null;
        // Nothing opens in place of a dead player's empty screen: Minecraft shows the death screen then, too.
        if (screen == null) return playing && minecraft.player.getHealth() <= 0 ? DialogScreen.death() : null;
        Class<?> kind = screen.getClass();
        if (kind == OptionsScreen.class) return new OptionsWindow(back, null);
        if (OPTIONS.containsKey(kind)) return new OptionsWindow(back, OPTIONS.get(kind));
        if (kind == ConfirmScreen.class || kind == ConfirmChatLinkScreen.class) return DialogScreen.confirm((ConfirmScreen) screen);
        if (kind == DisconnectedScreen.class) return DialogScreen.disconnected((DisconnectedScreen) screen);
        if (playing) {
            if (kind == GameMenuScreen.class) return new PauseScreen();
            if (kind == DeathScreen.class) return DialogScreen.death();
            if (kind == AchievementsScreen.class || kind == StatsScreen.class) return new ProgressWindow(back, kind == AchievementsScreen.class);
        }
        // Ours go back to the title screen, so not while a world is running.
        if (minecraft.world == null) {
            if (kind == MultiplayerScreen.class) return new ServersScreen();
            if (kind == SelectWorldScreen.class) return new WorldsScreen();
            if (kind == CreateWorldScreen.class) return new NewWorldScreen(null);
        }
        return VideoPage.inPlaceOf(screen);
    }
}
