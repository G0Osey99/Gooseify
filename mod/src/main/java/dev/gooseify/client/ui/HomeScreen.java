package dev.gooseify.client.ui;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.account.Accounts;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.gui.screen.menu.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.menu.options.OptionsScreen;
import net.minecraft.client.gui.screen.menu.world.SelectWorldScreen;
import net.minecraft.client.options.ServerListEntry;

/** What opens instead of Minecraft's title screen: Hypixel is one click away. */
public final class HomeScreen extends GooseScreen {
    private static final float LEFT = FullScreen.LEFT, W = 300;

    private final AccountMenu account = new AccountMenu(this);

    @Override
    protected float scale() {
        return FullScreen.homeScale();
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
        if (ui.wideButton("hypixel", "Play Hypixel", Icons.PLAY, x, y, W, 48, true)) {
            if (Accounts.signedOut()) account.add();
            else minecraft.openScreen(new ConnectScreen(this, minecraft, new ServerListEntry("Hypixel", "mc.hypixel.net", false)));
        }
        y += 60;
        if (ui.wideButton("servers", "Multiplayer", Icons.GLOBE, x, y, W, 42, false)) minecraft.openScreen(new MultiplayerScreen(this));
        y += 50;
        if (ui.wideButton("worlds", "Singleplayer", Icons.USER, x, y, W, 42, false)) minecraft.openScreen(new SelectWorldScreen(this));
        y += 58;
        float each = (W - 16) / 3;
        if (ui.button("mods", "Mods", x, y, each, 38, Ui.Style.PLAIN)) Menu.openMods(this);
        if (ui.button("options", "Options", x + each + 8, y, each, 38, Ui.Style.PLAIN)) minecraft.openScreen(new OptionsScreen(this, minecraft.options));
        if (ui.button("quit", "Quit", x + (each + 8) * 2, y, each, 38, Ui.Style.PLAIN)) minecraft.stop();

        String version = "Version " + Gooseify.version(), help = "Help on Discord";
        c.text(version, x, height - 28, 12, Theme.MUTED);
        float after = x + c.width(version, 12, Weight.MEDIUM) + 12;
        if (ui.button("discord", help, Icons.EXTERNAL_LINK, after, height - 44, ui.buttonWidth(help, Icons.EXTERNAL_LINK), 32, Ui.Style.QUIET, true)) openLink(Gooseify.DISCORD);
        PvpMods.NICK_HIDER.refresh();
        account.draw(ui, width - 28, height - 20);
    }

    @Override
    public void removed() {
        super.removed();
        // Nobody else shows how it ends, and an account mustn't change on the way into a server.
        Accounts.cancel();
    }

    @Override
    protected void close() {
        // Escape does nothing here, as on Minecraft's own title screen.
    }
}
