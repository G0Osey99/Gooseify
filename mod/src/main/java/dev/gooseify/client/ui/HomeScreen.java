package dev.gooseify.client.ui;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.Hud;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.gui.screen.menu.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.menu.options.OptionsScreen;
import net.minecraft.client.gui.screen.menu.world.SelectWorldScreen;
import net.minecraft.client.options.ServerListEntry;

/** What opens instead of Minecraft's title screen: Hypixel is one click away. */
public final class HomeScreen extends GooseScreen {
    private static final float LEFT = 96, W = 300;

    @Override
    protected float scale() {
        return Math.min(Hud.baseScale() * Modules.GENERAL.menuSize.asFloat() / 100, minecraft.height / 520f);
    }

    /** Also behind the menu when it is opened without a world. */
    static void backdrop(Canvas c, float width, float height) {
        c.rect(0, 0, width, height, Theme.WINDOW);
        float art = height * 1.05f;
        Brand.artwork(c, Math.max(LEFT + W + 40, width - art * 0.86f), height * 0.06f, art, 0xFF1D1D20);
    }

    @Override
    protected void draw(Ui ui, float width, float height) {
        Canvas c = ui.c;
        backdrop(c, width, height);

        float x = LEFT, y = height / 2 - 178;
        Brand.mark(c, x, y, 48);
        c.text("Gooseify", x + 64, y + 17, 28, Weight.STRONG, Theme.TEXT);
        c.text("Minecraft 1.8.9", x + 65, y + 41, 13, Theme.SOFT);
        y += 84;
        if (row(ui, "hypixel", "Play Hypixel", Icons.PLAY, x, y, 48, true)) {
            minecraft.openScreen(new ConnectScreen(this, minecraft, new ServerListEntry("Hypixel", "mc.hypixel.net", false)));
        }
        y += 60;
        if (row(ui, "servers", "Multiplayer", Icons.GLOBE, x, y, 42, false)) minecraft.openScreen(new MultiplayerScreen(this));
        y += 50;
        if (row(ui, "worlds", "Singleplayer", Icons.USER, x, y, 42, false)) minecraft.openScreen(new SelectWorldScreen(this));
        y += 58;
        float each = (W - 16) / 3;
        if (ui.button("mods", "Mods", x, y, each, 38, Ui.Style.PLAIN)) minecraft.openScreen(new Menu(this));
        if (ui.button("options", "Options", x + each + 8, y, each, 38, Ui.Style.PLAIN)) minecraft.openScreen(new OptionsScreen(this, minecraft.options));
        if (ui.button("quit", "Quit", x + (each + 8) * 2, y, each, 38, Ui.Style.PLAIN)) minecraft.stop();

        c.text("Version " + Gooseify.version(), x, height - 28, 12, Theme.MUTED);
        PvpMods.NICK_HIDER.refresh();
        String name = minecraft.getSession().getUsername();
        c.right("Signed in as " + name, width - 28, height - 28, 12, Weight.MEDIUM, Theme.MUTED);
    }

    /** A wide button with its label at the left. */
    private static boolean row(Ui ui, String id, String label, char icon, float x, float y, float h, boolean main) {
        Canvas c = ui.c;
        float t = ui.ease(id, ui.hit(x, y, W, h));
        int fill = main ? Theme.mix(Theme.accent(), 0xFFFFFFFF, t * 0.18f) : Theme.mix(Theme.RAISED, Theme.RAISED_HOVER, t);
        int ink = main ? Theme.ON_ACCENT : Theme.TEXT;
        c.rect(x, y, W, h, 8, fill);
        c.icon(icon, x + 25, y + h / 2, 17, main ? ink : Theme.SOFT);
        c.text(label, x + 46, y + h / 2, main ? 15.5f : 14, main ? Weight.STRONG : Weight.MEDIUM, ink);
        return ui.clicked(x, y, W, h);
    }

    @Override
    protected void close() {
        // Escape does nothing here, as on Minecraft's own title screen.
    }
}
