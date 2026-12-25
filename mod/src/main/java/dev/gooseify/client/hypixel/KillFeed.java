package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.module.hud.Spots;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.Server;
import dev.gooseify.core.parse.ChatLines;
import dev.gooseify.core.parse.Kill;
import net.minecraft.client.network.PlayerInfo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The last kills, each as who, how and whom. It says what the chat has just said, so it works without the player's stats. */
final class KillFeed extends HudModule {
    private static final float ROW = TextHud.HEIGHT, BETWEEN = 2, PAD = TextHud.PADDING, ICON = 14, GAP = 6;
    private static final long FADE = 250;

    private record Row(String killer, int killerColour, String dead, int deadColour, boolean last, long at) {
        static Row of(Kill kill, String formatted, long now) {
            return new Row(kill.killer(), colour(formatted, kill.killerAt()), kill.dead(), colour(formatted, 0), kill.last(), now);
        }

        private static int colour(String formatted, int at) {
            return at < 0 ? 0 : Theme.mc(Character.digit(ChatLines.colourAt(formatted, at), 16));
        }
    }

    private static final List<Row> SAMPLE = List.of(
            new Row("Gooseling", Theme.mc(0xC), "VoidWaddler", Theme.mc(0x9), false, 0),
            new Row("", 0, "DowntimeDuck", Theme.mc(0xA), false, 0),
            new Row("GanderGambit", Theme.mc(0xE), "MidIsMine_404", Theme.mc(0x9), true, 0));

    private final Slider rows = slider("rows", "Most at once", 4, 1, 10, 1);
    private final Slider stay = slider("stay", "Each stays for", 6, 2, 20, 1).unit(" s");
    private final Toggle finals = toggle("finals", "Only final kills", false).about("For Bed Wars. Other games have none to show");
    private final Toggle hide = toggle("hide", "Hide them in the chat", false).about("Every kill then shows only here");

    private final List<Row> feed = new ArrayList<>();
    /** Everyone seen in this world. Whoever is out leaves the player list, sometimes before the chat says why. */
    private final Set<String> players = new HashSet<>();
    private List<Row> shown = List.of();
    private float[] widths = new float[0];
    private float aside;
    private String self = "";
    private int ticks;

    KillFeed() {
        super("kill-feed", "Kill feed", "Who killed whom", Icons.SKULL, Category.HYPIXEL, false, Spots.killFeed());
        keywords("death final kills list log bed wars skywars duels");
        styled();
    }

    @Override
    public void tick() {
        if (ticks++ % 10 != 0 || !Server.onHypixel()) return;
        for (PlayerInfo info : mc.getNetworkHandler().getOnlinePlayers()) if (info.getProfile().getName() != null) players.add(info.getProfile().getName());
        // Under a nick, the player list has your own id with another name.
        PlayerInfo own = mc.getNetworkHandler().getOnlinePlayer(mc.player.getUuid());
        self = own == null || own.getProfile().getName() == null ? mc.getSession().getUsername() : own.getProfile().getName();
        players.add(self);
    }

    @Override
    public boolean chat(String formatted, String plain) {
        if (!Server.onHypixel()) return false;
        Kill kill = Kill.read(ChatLines.clean(formatted), players::contains).orElse(null);
        if (kill == null || finals.on() && !kill.last()) return false;
        feed.add(Row.of(kill, formatted, System.currentTimeMillis()));
        return hide.on();
    }

    @Override
    public void worldChanged() {
        feed.clear();
        players.clear();
        ticks = 0;
    }

    @Override
    protected void onDisable() {
        worldChanged();
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        if (sample) {
            shown = SAMPLE.subList(0, Math.min(SAMPLE.size(), rows.asInt()));
        } else {
            long gone = System.currentTimeMillis() - stay.asInt() * 1000L;
            feed.removeIf(row -> row.at <= gone);
            while (feed.size() > rows.asInt()) feed.removeFirst();
            shown = feed;
        }
        if (shown.isEmpty()) return false;
        if (widths.length < shown.size()) widths = new float[shown.size()];
        width = 0;
        for (int i = 0; i < shown.size(); i++) {
            Row row = shown.get(i);
            float killer = row.killer.isEmpty() ? 0 : c.width(row.killer, TextHud.SIZE, weight(row.killer)) + GAP;
            widths[i] = PAD * 2 + killer + ICON + GAP + c.width(row.dead, TextHud.SIZE, weight(row.dead));
            width = Math.max(width, widths[i]);
        }
        height = shown.size() * (ROW + BETWEEN) - BETWEEN;
        aside = sample ? 0 : aside(c);
        return true;
    }

    /** How much further right it goes for the player table, which is wider the more columns it has. Not once either is moved. */
    private float aside(Canvas c) {
        PlayerTable table = HypixelMods.TABLE;
        if (isMoved() || table.isMoved() || !table.active() || !table.layout(c, false)) return 0;
        return Math.max(0, table.place.x + table.width() * table.place.scale + Spots.EDGE - place.x);
    }

    /** Your own name stands out. */
    private Weight weight(String name) {
        return name.equals(self) ? Weight.STRONG : style().weight();
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        HudStyle style = style();
        long now = System.currentTimeMillis();
        for (int i = 0; i < shown.size(); i++) {
            Row row = shown.get(i);
            float left = sample || Modules.GENERAL.reduceMotion.on() ? 1 : Math.clamp((row.at + stay.asInt() * 1000L - now) / (float) FADE, 0f, 1f);
            // Against the edge of the screen it was put at.
            c.push(aside + (place.column == 2 ? width - widths[i] : place.column == 1 ? (width - widths[i]) / 2 : 0), i * (ROW + BETWEEN), 1, left);
            style.panel(c, 0, 0, widths[i], ROW);
            float x = PAD, y = ROW / 2;
            if (!row.killer.isEmpty()) x += style.write(c, row.killer, x, y, TextHud.SIZE, weight(row.killer), row.killerColour) + GAP;
            // A skull for whoever is out for good, or did it to themselves.
            c.icon(row.last || row.killer.isEmpty() ? Icons.SKULL : Icons.SWORD, x + ICON / 2, y, ICON, row.last ? Theme.BAD : style.label.argb());
            style.write(c, row.dead, x + ICON + GAP, y, TextHud.SIZE, weight(row.dead), row.deadColour);
            c.pop();
        }
    }
}
