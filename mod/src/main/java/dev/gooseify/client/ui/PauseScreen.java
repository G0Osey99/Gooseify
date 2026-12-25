package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.menu.TitleScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.MultiplayerScreen;
import net.minecraft.client.options.ServerListEntry;
import net.minecraft.realms.RealmsBridge;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableText;
import net.minecraft.world.WorldSettings.GameMode;

/** What Escape opens while playing. */
public final class PauseScreen extends GooseScreen {
    private static final float W = 372, PAD = 20, ROW = 42, GAP = 8;

    private boolean sure;
    private GameMode lanMode = GameMode.SURVIVAL;
    private boolean lanCheats;

    @Override
    protected float scale() {
        return WindowScreen.fitting(W, 500);
    }

    @Override
    protected void draw(Ui ui, float width, float height) {
        Canvas c = ui.c;
        boolean alone = minecraft.isIntegratedServerRunning(), lan = minecraft.isSingleplayer() && !minecraft.getServer().isPublished();
        float t = Modules.GENERAL.reduceMotion.on() ? 1 : Ui.easeOut(age() / 0.16f);
        float h = 72 + (ROW + GAP) * (lan ? 6 : 5) + 12 + PAD - GAP, grow = 0.985f + 0.015f * t;
        c.rect(0, 0, width, height, Theme.alpha(Theme.SCRIM, t));
        c.push((width - W * grow) / 2, (height - h * grow) / 2, grow, t);
        c.rect(-1, -1, W + 2, h + 2, 13, Theme.HAIRLINE_STRONG);
        c.rect(0, 0, W, h, 12, Theme.WINDOW);
        Brand.mark(c, PAD, 20, 34);
        String where = where();
        c.text(Words.of("menu.game"), PAD + 46, where.isEmpty() ? 37 : 28, 16, Weight.STRONG, Theme.TEXT);
        c.text(c.fit(where, W - PAD * 2 - 46, 12.5f, Weight.MEDIUM), PAD + 46, 47, 12.5f, Theme.SOFT);

        float y = 72, w = W - PAD * 2, half = (w - GAP) / 2;
        if (ui.wideButton("back", Words.of("menu.returnToGame"), Icons.PLAY, PAD, y, w, ROW, true)) close();
        y += ROW + GAP;
        if (ui.wideButton("options", Words.of("menu.options"), Icons.SETTINGS, PAD, y, w, ROW, false)) {
            minecraft.openScreen(new OptionsWindow(this, null));
        }
        y += ROW + GAP;
        if (ui.wideButton("mods", "Mods and HUDs", Icons.LAYOUT_GRID, PAD, y, w, ROW, false)) Menu.openMods(this);
        y += ROW + GAP;
        if (ui.wideButton("achievements", Words.of("gui.achievements"), Icons.TROPHY, PAD, y, half, ROW, false)) minecraft.openScreen(new ProgressWindow(this, true));
        if (ui.wideButton("stats", Words.of("gui.stats"), Icons.CHART_NO_AXES_COLUMN, PAD + half + GAP, y, half, ROW, false)) minecraft.openScreen(new ProgressWindow(this, false));
        y += ROW + GAP;
        if (lan) {
            if (ui.wideButton("lan", Words.of("menu.shareToLan"), Icons.NETWORK, PAD, y, w, ROW, false)) ask(shareToLan());
            y += ROW + GAP;
        }
        c.hairline(PAD, y + 2, w, Theme.HAIRLINE);
        y += 12;
        String leave = sure ? "Click again to disconnect" : Words.of(alone ? "menu.returnToMenu" : "menu.disconnect");
        if (ui.wideButton("leave", leave, Icons.LOG_OUT, PAD, y, w, ROW, false)) {
            sure = PvpMods.INTERFACE.asksToDisconnect();
            if (!sure) later(PauseScreen::leaveWorld);
        }
        c.pop();
    }

    /** The world's name, or what the server is called in the player's list. */
    private String where() {
        if (minecraft.isSingleplayer()) return minecraft.getServer().getWorldName();
        ServerListEntry server = minecraft.getCurrentServerEntry();
        return server == null || server.name == null ? "" : server.name;
    }

    private Sheet shareToLan() {
        GameMode[] modes = {GameMode.SURVIVAL, GameMode.CREATIVE, GameMode.ADVENTURE, GameMode.SPECTATOR};
        String[] names = new String[modes.length];
        for (int i = 0; i < modes.length; i++) names[i] = Words.of("selectWorld.gameMode." + modes[i].getKey());
        return new Sheet(Words.of("lanServer.title"), Words.of("lanServer.otherPlayers")).body(76, (ui, x, y, w) -> {
            lanMode = modes[ui.segments("lan+mode", names, java.util.List.of(modes).indexOf(lanMode), x, y, w)];
            ui.c.text(Words.of("selectWorld.allowCommands"), x, y + 58, Ui.BODY, Theme.TEXT);
            lanCheats = ui.toggle("lan+cheats", lanCheats, x + w - Ui.SWITCH_W, y + 48);
        }).answer(Words.of("lanServer.start"), Ui.Style.ACCENT, () -> {
            minecraft.openScreen(null);
            String port = minecraft.getServer().publish(lanMode, lanCheats);
            Text said = port == null ? new LiteralText("commands.publish.failed") : new TranslatableText("commands.publish.started", port);
            minecraft.gui.getChat().addMessage(said);
        }).cancel();
    }

    /** To the title screen from a world of your own, to the server list from a server. */
    private static void leaveWorld() {
        Minecraft minecraft = Minecraft.getInstance();
        boolean alone = minecraft.isIntegratedServerRunning(), realms = minecraft.isConnectedToRealms();
        TitleScreen title = new TitleScreen();
        disconnect();
        if (realms) new RealmsBridge().createMainMenuScreen(title);
        else minecraft.openScreen(alone ? title : new MultiplayerScreen(title));
    }

    /** Out of the world or the server. Something else has to be opened after it. */
    static void disconnect() {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.world.disconnect();
        minecraft.setWorld(null);
    }

    /** As Minecraft's own does, so a world played alone waits. */
    @Override
    public boolean shouldPauseGame() {
        return true;
    }
}
