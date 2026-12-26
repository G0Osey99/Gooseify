package dev.gooseify.client.hypixel;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.config.Config;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.pvp.PvpMods;
import dev.gooseify.client.replay.Recorder;
import dev.gooseify.client.ui.HudEditor;
import dev.gooseify.client.ui.Menu;
import dev.gooseify.client.ui.Notices;
import dev.gooseify.client.util.Server;
import dev.gooseify.core.Effect;
import dev.gooseify.core.NoticeKind;
import dev.gooseify.core.Settings;
import dev.gooseify.core.game.GooseifyCore;
import dev.gooseify.core.game.Snapshot;
import dev.gooseify.core.game.TabEntry;
import dev.gooseify.core.parse.Generators;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.parse.Sidebar;
import dev.gooseify.core.stats.GameMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.ArmorStandEntity;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardScore;
import net.minecraft.scoreboard.team.Team;
import net.minecraft.text.LiteralText;
import org.apache.commons.lang3.text.WordUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Joins the stats engine to the game: tells it what's on the screen, and does what it asks. Client thread only. */
public final class StatsEngine {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final long STALLED_MS = 500;

    private static GooseifyCore core;
    private static volatile Settings settings = Settings.builder().build();
    private static int settingsFrom = -1;
    private static boolean fed, everFed;
    private static int tick;
    private static GameMode game;
    private static long tickedAt;
    private static final Map<String, String> TAB_NAMES = new HashMap<>();

    private StatsEngine() {
    }

    public static void start() {
        ApiKeys.load();
        start(GooseifyCore.create(Config.folder().resolve("stats"), () -> settings, Gooseify.version()));
    }

    /** For tests: an engine that doesn't use the internet. */
    public static void start(GooseifyCore engine) {
        if (core != null) core.close();
        core = engine;
        playerChanged();
    }

    /** Another account plays from here on. */
    public static void playerChanged() {
        if (core != null) core.setSelf(MC.getSession().getUsername(), MC.getSession().getUuid());
    }

    public static Settings settings() {
        return settings;
    }

    public static void stop() {
        if (core != null) core.close();
        core = null;
    }

    public static GooseifyCore core() {
        return core;
    }

    public static Snapshot snapshot() {
        return core.snapshot();
    }

    /** A key was saved. Looking up the player themselves asks every service once, so the page can say whether it works. */
    static void tryKeys() {
        settings = HypixelMods.settings(everFed);
        core.hypixel().retry(MC.getSession().getUsername());
    }

    /** On Hypixel, and switched on. */
    public static boolean running() {
        return core != null && fed;
    }

    static boolean inBedWars() {
        return running() && snapshot().place() == Place.GAME && snapshot().playing().mode() == GameMode.BEDWARS;
    }

    // --- Every tick ---

    public static void tick() {
        if (core == null) return;
        tick++;
        profiles();
        if (settingsFrom != Config.changes()) {
            settingsFrom = Config.changes();
            settings = HypixelMods.settings(everFed);
        }
        boolean feed = MC.world != null && MC.player != null && HypixelMods.STATS.isOn() && Server.onHypixel();
        if (feed != fed) {
            fed = feed;
            core.serverChanged();
            playerChanged();
            ChatTagger.clear();
            if (feed && !everFed) {
                everFed = true;
                settingsFrom = -1;
            }
        }
        if (feed) feed();
        core.chatBatchEnd();
        core.stalled(false);
        core.menuOpen(MC.screen instanceof Menu);
        core.tick();
        for (Effect effect : core.effects()) apply(effect);
        ChatTagger.tick();
        Snapshot game = inBedWars() ? snapshot() : null;
        PvpMods.CUSTOM_SOUNDS.follow(game);
        Recorder.follow(game);
        tickedAt = System.currentTimeMillis();
    }

    private static void feed() {
        if (tick % 5 == 0) {
            TAB_NAMES.clear();
            List<TabEntry> players = new ArrayList<>();
            for (PlayerInfo info : MC.getNetworkHandler().getOnlinePlayers()) {
                String name = info.getProfile().getName();
                if (name == null) continue;
                var id = info.getProfile().getId();
                players.add(new TabEntry(name, id == null ? "" : id.toString(), Team.getMemberDisplayName(info.getTeam(), name), info.getPing()));
            }
            // Under a nick, the list has the player's own id with another name. The dead aren't on it.
            PlayerInfo own = MC.getNetworkHandler().getOnlinePlayer(MC.player.getUuid());
            if (own != null && own.getProfile().getName() != null) core.setListedAs(own.getProfile().getName());
            core.tabList(players);
            sidebar();
        }
        if (tick % 10 == 0 && inBedWars()) core.floatingTexts(floatingTexts());
    }

    private static void sidebar() {
        ScoreboardObjective shown = MC.world.getScoreboard().getDisplayObjective(1);
        core.sidebar(lines(shown), shown == null ? "" : shown.getDisplayName());
    }

    /** What the sidebar says, from the top. */
    private static List<String> lines(ScoreboardObjective shown) {
        if (shown == null) return List.of();
        Scoreboard board = MC.world.getScoreboard();
        List<String> lines = new ArrayList<>();
        for (ScoreboardScore score : board.getScores(shown)) {
            String owner = score.getOwner();
            if (owner != null && !owner.startsWith("#")) lines.add(Team.getMemberDisplayName(board.getTeamOfMember(owner), owner));
        }
        return lines.reversed();  // the highest score is at the top
    }

    /** What Hypixel's sidebar says now, with the player's stats on or off. Not for every tick. */
    public static Sidebar readSidebar() {
        ScoreboardObjective shown = MC.world.getScoreboard().getDisplayObjective(1);
        return shown == null ? Sidebar.NONE : Sidebar.read(lines(shown).stream().map(Sidebar::text).toList(), Sidebar.text(shown.getDisplayName()));
    }

    /** Which game that sidebar says it is, "Murder Mystery" say, or "" without one. */
    public static String sidebarTitle() {
        ScoreboardObjective shown = MC.world.getScoreboard().getDisplayObjective(1);
        return shown == null ? "" : WordUtils.capitalizeFully(Sidebar.text(shown.getDisplayName()).strip());
    }

    /**
     * Changes profile with the game. It reads the sidebar itself, since a profile can have the player's stats off, and
     * waits while the menu or the HUD editor is open: what's being changed there belongs to the profile it was opened in.
     */
    private static void profiles() {
        if (tick % 10 != 0 || !Config.switchesByGame() || MC.screen instanceof Menu || MC.screen instanceof HudEditor) return;
        GameMode now = null;
        if (MC.world != null && Server.onHypixel()) {
            Sidebar read = readSidebar();
            if (read.place() == Place.UNKNOWN) return;  // it's gone for a moment between two servers
            if (read.place() != Place.HUB) now = read.mode();
        }
        // Twice in a row, since a sidebar can be caught half written.
        if (now == game) Config.playing(now);
        game = now;
    }

    private static List<Generators.FloatingText> floatingTexts() {
        List<Generators.FloatingText> texts = new ArrayList<>();
        for (Entity entity : MC.world.getEntities()) {
            if (entity instanceof ArmorStandEntity && entity.hasCustomName()) {
                texts.add(new Generators.FloatingText(entity.x, entity.z, entity.getCustomName()));
            }
        }
        return texts;
    }

    private static void apply(Effect effect) {
        switch (effect) {
            case Effect.Print print -> {
                if (MC.player != null) MC.gui.getChat().addMessage(new LiteralText(print.text()));
            }
            case Effect.Send send -> {
                if (MC.player != null && fed) MC.player.sendChat(send.message());
            }
            case Effect.Notify notify -> Notices.show(icon(notify.kind()), 0xFF000000 | notify.color(), notify.title(), notify.body());
        }
    }

    private static char icon(NoticeKind kind) {
        return switch (kind) {
            case PARTY, INVITE -> Icons.USERS;
            case TAGGED -> Icons.SHIELD_ALERT;
            case BED, OTHER_BED -> Icons.BED;
            case TRAP -> Icons.TRIANGLE_ALERT;
            case POTION -> Icons.HOURGLASS;
            case ITEM -> Icons.PACKAGE;
        };
    }

    // --- From the game ---

    /** A chat line as it arrives. True to hide it. */
    public static boolean chat(String formatted) {
        if (!running()) return false;
        // Lines that piled up while the game was loading arrive in one tick, without belonging together.
        if (System.currentTimeMillis() - tickedAt > STALLED_MS) core.stalled(true);
        return core.chat(formatted, tick);
    }

    public static void title(String title, String subtitle) {
        if (running()) core.title(title, subtitle);
    }

    /** True if what was typed was for us, and mustn't be sent. */
    public static boolean command(String typed) {
        return running() && HypixelMods.CHAT.isOn() && core.command(typed);
    }

    public static void worldChanged() {
        if (core != null && MC.world == null) core.serverChanged();
    }

    /** A name in the player list, with stats if there are any. Asked for many times a frame, so it's remembered. */
    public static String tabName(String name, String shown) {
        if (!running() || !PvpMods.PLAYER_LIST.addsStats() || name == null) return shown;
        return TAB_NAMES.computeIfAbsent(name, n -> core.tabName(n, shown).orElse(shown));
    }
}
