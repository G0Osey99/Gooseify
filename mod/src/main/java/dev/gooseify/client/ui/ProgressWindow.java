package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.StatsListener;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.entity.Entities;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.ClientStatusC2SPacket;
import net.minecraft.stat.ItemStat;
import net.minecraft.stat.PlayerStats;
import net.minecraft.stat.Stat;
import net.minecraft.stat.Stats;
import net.minecraft.stat.achievement.AchievementStat;
import net.minecraft.stat.achievement.Achievements;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Achievements and statistics, which Minecraft has as two screens. The server sends them when this opens. */
public final class ProgressWindow extends WindowScreen implements StatsListener {
    private enum Tab {
        ACHIEVEMENTS("gui.achievements", Icons.TROPHY),
        GENERAL("stat.generalButton", Icons.CHART_NO_AXES_COLUMN),
        BLOCKS("stat.blocksButton", Icons.BLOCKS),
        ITEMS("stat.itemsButton", Icons.PICKAXE),
        MOBS("stat.mobsButton", Icons.SKULL);

        final String key;
        final char icon;

        Tab(String key, char icon) {
            this.key = key;
            this.icon = icon;
        }
    }

    /** One line of a table: something in the game, and what was done with it. A stat it can't have is null. */
    private record Counted(ItemStack stack, String name, Stat[] stats) {
    }

    private static final float COLUMN = 116, LINE = 40;

    private final Screen back;
    private Tab tab;
    private PlayerStats stats;
    private boolean ready;
    private List<Counted> table = List.of();
    private int sorted;

    ProgressWindow(Screen back, boolean achievements) {
        this.back = back;
        tab = achievements ? Tab.ACHIEVEMENTS : Tab.GENERAL;
    }

    @Override
    public void init() {
        super.init();
        stats = minecraft.player.getStats();
        if (!ready) minecraft.getNetworkHandler().sendPacket(new ClientStatusC2SPacket(ClientStatusC2SPacket.Status.REQUEST_STATS));
    }

    @Override
    public void onStatsReady() {
        ready = true;
        open(tab);
    }

    private void open(Tab next) {
        tab = next;
        sorted = 0;
        ui.scrollToTop("progress");
        if (next == Tab.BLOCKS) table = counted(Stats.MINED, Stats.BLOCKS_MINED, Stats.ITEMS_CRAFTED, Stats.ITEMS_USED);
        if (next == Tab.ITEMS) table = counted(Stats.USED, Stats.ITEMS_USED, Stats.ITEMS_CRAFTED, Stats.ITEMS_BROKEN);
        sort();
    }

    private List<Counted> counted(List<ItemStat> of, Stat[]... columns) {
        List<Counted> found = new ArrayList<>();
        for (ItemStat each : of) {
            Item item = each.getItem();
            Stat[] mine = new Stat[columns.length];
            boolean any = false;
            for (int i = 0; i < mine.length; i++) {
                mine[i] = columns[i][Item.getId(item)];
                any |= count(mine[i]) > 0;
            }
            if (!any) continue;
            ItemStack stack = new ItemStack(item);
            found.add(new Counted(stack, I18n.translate(stack.getTranslationKey() + ".name").strip(), mine));
        }
        return found;
    }

    private int count(Stat stat) {
        return stat == null ? 0 : stats.get(stat);
    }

    private void sort() {
        table = table.stream().sorted(Comparator.comparingInt((Counted each) -> count(each.stats[sorted])).reversed()).toList();
    }

    @Override
    protected void close() {
        minecraft.openScreen(back);
    }

    /** As Minecraft's own do once the numbers are there. Before that the world has to run, or it never sends them. */
    @Override
    public boolean shouldPauseGame() {
        return ready;
    }

    @Override
    protected void sidebar(Ui ui) {
        ui.c.icon(Icons.TROPHY, 33, 32, 18, Theme.accent());
        ui.c.text(Words.english() ? "Progress" : Words.of("gui.stats"), 52, 32, 15, Weight.STRONG, Theme.TEXT);
        float y = 60;
        for (Tab each : Tab.values()) {
            if (navigate(ui, Words.of(each.key), each.icon, each == tab, y, 34, wordSize()) && each != tab && ready) open(each);
            y += 38;
        }
        if (ui.button("done", Words.of("gui.done"), 12, H - 52, SIDEBAR - 24, 36, Ui.Style.PLAIN)) close();
    }

    @Override
    protected void page(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        c.text(Words.of(tab.key), x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        if (!ready) {
            c.centred(Words.of("multiplayer.downloadingStats"), x + w / 2, y + h / 2 - 20, 14, Weight.MEDIUM, Theme.MUTED);
            return;
        }
        switch (tab) {
            case ACHIEVEMENTS -> achievements(ui, x, y, w, h);
            case GENERAL -> general(ui, x, y + 48, w, h - 48 + MARGIN);
            case BLOCKS -> table(ui, new String[]{"stat.mined", "stat.crafted", "stat.used"}, x, y + 48, w, h - 48 + MARGIN);
            case ITEMS -> table(ui, new String[]{"stat.used", "stat.crafted", "stat.depleted"}, x, y + 48, w, h - 48 + MARGIN);
            case MOBS -> mobs(ui, x, y + 48, w, h - 48 + MARGIN);
        }
    }

    private void achievements(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        List<AchievementStat> all = Achievements.ALL;
        int done = (int) all.stream().filter(stats::hasAchievement).count();
        float bar = 160;
        c.right(done + " / " + all.size(), x + w - bar - 12, y + 17, 13, Weight.MEDIUM, Theme.SOFT);
        c.rect(x + w - bar, y + 14, bar, 6, 3, Theme.RAISED);
        if (done > 0) c.rect(x + w - bar, y + 14, Math.max(6, bar * done / all.size()), 6, 3, Theme.accent());

        float top = y + 48, view = h - 48 + MARGIN, each = (w - 10) / 2, rowH = 78;
        ui.beginScroll("progress", x, top, w + 14, view);
        for (int i = 0; i < all.size(); i++) {
            float ax = x + i % 2 * (each + 10), ay = top + i / 2 * rowH;
            if (c.showing(ay, rowH)) achievement(ui, all.get(i), ax, ay, each, rowH - 10);
        }
        ui.endScroll("progress", x, top, w + 14, view, (all.size() + 1) / 2 * rowH);
    }

    private void achievement(Ui ui, AchievementStat it, float x, float y, float w, float h) {
        Canvas c = ui.c;
        boolean done = stats.hasAchievement(it), open = done || stats.hasParentAchievement(it);
        c.rect(x, y, w, h, 10, Theme.CARD);
        c.border(x, y, w, h, 10, 1, Theme.HAIRLINE);
        c.push(0, 0, 1, open ? 1 : 0.5f);
        c.rect(x + 12, y + 14, 40, 40, 8, Theme.RAISED);
        c.item(it.icon, x + 16, y + 18, 32, false);
        float left = x + 64, room = w - 64 - 36;
        c.text(c.fit(Words.plain(it.getDecoratedName().getString()), room, Ui.BODY, Weight.STRONG), left, y + 17, Ui.BODY, Weight.STRONG, Theme.TEXT);
        String about = open ? it.getDescription() : Words.say("achievement.requires", Words.plain(it.parent.getDecoratedName().getString()));
        List<String> lines = ui.wrap(about, Ui.SMALL, room + 24);
        for (int i = 0; i < Math.min(2, lines.size()); i++) c.text(lines.get(i), left, y + 36 + i * 16, Ui.SMALL, Theme.MUTED);
        c.pop();
        if (done) c.icon(Icons.CHECK, x + w - 20, y + 17, 16, Theme.accent());
        else if (!open) c.icon(Icons.LOCK, x + w - 20, y + 17, 14, Theme.MUTED);
    }

    private void general(Ui ui, float x, float top, float w, float view) {
        Canvas c = ui.c;
        ui.beginScroll("progress", x, top, w + 14, view);
        float rowH = 36, h = Stats.GENERAL.size() * rowH, at = top;
        c.rect(x, top, w, h, 10, Theme.CARD);
        c.border(x, top, w, h, 10, 1, Theme.HAIRLINE);
        for (Stat stat : Stats.GENERAL) {
            if (at > top) c.hairline(x + SettingRows.PAD, at, w - SettingRows.PAD * 2, Theme.HAIRLINE);
            int value = stats.get(stat);
            c.text(Words.plain(stat.getDecoratedName().getString()), x + SettingRows.PAD, at + rowH / 2, Ui.BODY, Theme.TEXT);
            c.right(stat.format(value), x + w - SettingRows.PAD, at + rowH / 2, 13, Weight.MEDIUM, value == 0 ? Theme.MUTED : Theme.SOFT);
            at += rowH;
        }
        ui.endScroll("progress", x, top, w + 14, view, h + 8);
    }

    private void table(Ui ui, String[] columns, float x, float top, float w, float view) {
        Canvas c = ui.c;
        if (table.isEmpty()) {
            nothing(c, x, top, w, view);
            return;
        }
        for (int i = 0; i < columns.length; i++) {
            float right = x + w - SettingRows.PAD - (columns.length - 1 - i) * COLUMN;
            String name = Words.of(columns[i]);
            boolean mine = i == sorted, over = ui.hit(right - COLUMN + 8, top - 4, COLUMN, 26);
            c.right(c.fit(name, COLUMN - 12, Ui.SMALL, Weight.STRONG), right, top + 9, Ui.SMALL, Weight.STRONG, mine ? Theme.TEXT : over ? Theme.SOFT : Theme.MUTED);
            if (ui.clicked(right - COLUMN + 8, top - 4, COLUMN, 26) && !mine) {
                sorted = i;
                sort();
                ui.scrollToTop("progress");
            }
        }
        top += 26;
        view -= 26;
        ui.beginScroll("progress", x, top, w + 14, view);
        float h = table.size() * LINE, at = top;
        c.rect(x, top, w, h, 10, Theme.CARD);
        c.border(x, top, w, h, 10, 1, Theme.HAIRLINE);
        for (Counted each : table) {
            if (at > top) c.hairline(x + SettingRows.PAD, at, w - SettingRows.PAD * 2, Theme.HAIRLINE);
            if (c.showing(at, LINE)) c.item(each.stack, x + SettingRows.PAD, at + 8, 24, false);
            c.text(c.fit(each.name, w - columns.length * COLUMN - 68, Ui.BODY, Weight.MEDIUM), x + 50, at + LINE / 2, Ui.BODY, Theme.TEXT);
            for (int i = 0; i < columns.length; i++) {
                int value = count(each.stats[i]);
                c.right(value == 0 ? "\u2013" : each.stats[i].format(value), x + w - SettingRows.PAD - (columns.length - 1 - i) * COLUMN, at + LINE / 2,
                        13, Weight.MEDIUM, value == 0 ? Theme.DISABLED : i == sorted ? Theme.TEXT : Theme.SOFT);
            }
            at += LINE;
        }
        ui.endScroll("progress", x, top, w + 14, view, h + 8);
    }

    private void mobs(Ui ui, float x, float top, float w, float view) {
        Canvas c = ui.c;
        List<Entities.SpawnEggData> met = Entities.SPAWN_EGG_DATA.values().stream().filter(Objects::nonNull)
                .filter(each -> count(each.killEntityStat) > 0 || count(each.entityKilledByStat) > 0)
                .sorted(Comparator.comparingInt((Entities.SpawnEggData each) -> count(each.killEntityStat)).reversed()).toList();
        if (met.isEmpty()) {
            nothing(c, x, top, w, view);
            return;
        }
        ui.beginScroll("progress", x, top, w + 14, view);
        float rowH = 56, h = met.size() * rowH, at = top;
        c.rect(x, top, w, h, 10, Theme.CARD);
        c.border(x, top, w, h, 10, 1, Theme.HAIRLINE);
        for (Entities.SpawnEggData each : met) {
            if (at > top) c.hairline(x + SettingRows.PAD, at, w - SettingRows.PAD * 2, Theme.HAIRLINE);
            String name = I18n.translate("entity." + Entities.getKey(each.id) + ".name");
            int killed = count(each.killEntityStat), by = count(each.entityKilledByStat);
            String mine, theirs;
            if (Words.english()) {
                mine = killed == 0 ? "You never killed one" : "You killed " + killed;
                theirs = by == 0 ? "It never killed you" : by == 1 ? "It killed you once" : "It killed you " + by + " times";
            } else {
                mine = killed == 0 ? Words.say("stat.entityKills.none", name) : Words.say("stat.entityKills", killed, name);
                theirs = by == 0 ? Words.say("stat.entityKilledBy.none", name) : Words.say("stat.entityKilledBy", name, by);
            }
            c.text(name, x + SettingRows.PAD, at + 19, Ui.BODY, Theme.TEXT);
            c.text(c.fit(mine + "  \u00b7  " + theirs, w - SettingRows.PAD * 2, Ui.SMALL, Weight.MEDIUM), x + SettingRows.PAD, at + 38, Ui.SMALL, Theme.MUTED);
            at += rowH;
        }
        ui.endScroll("progress", x, top, w + 14, view, h + 8);
    }

    private static void nothing(Canvas c, float x, float top, float w, float view) {
        c.centred("Nothing yet", x + w / 2, top + view / 2 - 40, 14, Weight.MEDIUM, Theme.MUTED);
    }
}
