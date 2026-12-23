package dev.gooseify.client.ui;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import net.minecraft.world.WorldData;
import net.minecraft.world.WorldSettings.GameMode;
import net.minecraft.world.storage.WorldSaveInfo;
import net.minecraft.world.storage.WorldStorage;
import net.minecraft.world.storage.exception.WorldStorageException;

import java.text.DateFormat;
import java.util.Date;
import java.util.List;

/** The player's own worlds, the one played last at the top. */
public final class WorldsScreen extends FullScreen {
    private static final float ROW = 72, BUTTONS = 210;

    private List<WorldSaveInfo> worlds;
    private String name = "";

    @Override
    public void init() {
        super.init();
        load();
    }

    private void load() {
        try {
            worlds = minecraft.getWorldStorageSource().getAll().stream().sorted().toList();
        } catch (WorldStorageException e) {
            Gooseify.LOG.error("Can't list the worlds", e);
            worlds = null;
        }
        chosen = -1;
    }

    @Override
    protected String title() {
        return Words.english() ? "Singleplayer" : Words.of("selectWorld.title");
    }

    @Override
    protected void actions(Ui ui, float right, float mid) {
        String make = Words.of("selectWorld.newWorld");
        float w = ui.buttonWidth(make, Icons.PLUS);
        // With nothing to play yet, this is what to do here.
        Ui.Style style = worlds != null && worlds.isEmpty() ? Ui.Style.ACCENT : Ui.Style.PLAIN;
        if (ui.button("new", make, Icons.PLUS, right - w, mid - 18, w, 36, style, worlds != null)) minecraft.openScreen(new NewWorldScreen(null));
    }

    @Override
    protected void content(Ui ui, float x, float y, float w, float h) {
        if (worlds == null) {
            nothing(ui, Icons.TRIANGLE_ALERT, "Can't open your worlds", "The \u201csaves\u201d folder can't be read", x, y, w);
            return;
        }
        if (worlds.isEmpty()) {
            nothing(ui, Icons.EARTH, "No worlds yet", "The ones you make show up here", x, y, w);
            return;
        }
        WorldSaveInfo play = keys(ui, "worlds", worlds.size(), ROW) ? worlds.get(chosen) : null;
        ui.beginScroll("worlds", x, y, w + 14, h);
        for (int i = 0; i < worlds.size(); i++) {
            float at = y + i * ROW;
            if (ui.c.showing(at, ROW) && world(ui, i, x, at, w)) play = worlds.get(i);
        }
        ui.endScroll("worlds", x, y, w + 14, h, worlds.size() * ROW + 24);
        if (play != null) play(play);
    }

    private String name(WorldSaveInfo world) {
        String name = world.getName();
        return name == null || name.isEmpty() ? Words.of("selectWorld.world") + " " + (worlds.indexOf(world) + 1) : name;
    }

    /** True if it's to be played. */
    private boolean world(Ui ui, int index, float x, float y, float w) {
        Canvas c = ui.c;
        WorldSaveInfo world = worlds.get(index);
        float h = ROW - 8, mid = y + h / 2, bx = x + w - BUTTONS;
        boolean open = index == chosen || ui.hit(x, y, w, h);
        boolean play = row(ui, index, x, y, w, h, open && ui.hit(bx, y, BUTTONS, h));
        GameMode mode = world.getGameMode();
        char icon = world.isHardcore() ? Icons.SKULL : mode == GameMode.CREATIVE ? Icons.BLOCKS : mode == GameMode.ADVENTURE ? Icons.MAP : mode == GameMode.SPECTATOR ? Icons.EYE : Icons.PICKAXE;
        c.rect(x + 10, y + 10, h - 20, h - 20, 8, Theme.RAISED);
        c.icon(icon, x + h / 2, mid, 20, world.isHardcore() ? Theme.BAD : Theme.SOFT);

        // It says so in its name, but it's true for one that an older Minecraft made.
        String kind = world.isSameVersion() ? Words.of("selectWorld.conversion")
                : world.isHardcore() ? Words.of("selectWorld.gameMode.hardcore") : Words.of("selectWorld.gameMode." + mode.getKey());
        if (!world.isSameVersion() && world.areCheatsEnabled()) kind += ", " + (Words.english() ? "cheats" : Words.of("selectWorld.cheats"));
        String about = kind + "  \u00b7  " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(world.getLastPlayed()))
                // Java puts a thin space in there that our font doesn't have.
                .replace('\u202f', ' ');
        if (!world.getSaveName().equals(world.getName())) about += "  \u00b7  " + world.getSaveName();
        float left = x + h + 6, room = bx - left - 8;
        c.text(c.fit(name(world), room, 15, Weight.STRONG), left, mid - 10, 15, Weight.STRONG, Theme.TEXT);
        c.text(c.fit(about, room, 13, Weight.MEDIUM), left, mid + 11, 13, Theme.SOFT);

        if (!open) return play;
        if (ui.iconButton("rename" + index, Icons.PENCIL, Words.of("selectWorld.rename"), bx + 12, mid - 16, 32, Theme.SOFT)) rename(world);
        String again = Words.english() ? "Make another one like it" : Words.of("selectWorld.recreate");
        if (ui.iconButton("copy" + index, Icons.COPY, again, bx + 46, mid - 16, 32, Theme.SOFT)) again(world);
        if (ui.iconButton("delete" + index, Icons.TRASH_2, Words.of("selectWorld.delete"), bx + 80, mid - 16, 32, Theme.SOFT)) delete(world);
        return ui.button("play" + index, Words.english() ? "Play" : Words.of("selectWorld.select"), bx + 118, mid - 16, 76, 32, Ui.Style.ACCENT) || play;
    }

    private void play(WorldSaveInfo world) {
        String called = name(world);
        later(() -> {
            minecraft.openScreen(null);
            if (minecraft.getWorldStorageSource().exists(world.getSaveName())) minecraft.startGame(world.getSaveName(), called, null);
        });
    }

    private void again(WorldSaveInfo world) {
        WorldStorage storage = minecraft.getWorldStorageSource().get(world.getSaveName(), false);
        WorldData data = storage.loadData();
        storage.forceSave();
        if (data != null) later(() -> minecraft.openScreen(new NewWorldScreen(data)));
    }

    private void rename(WorldSaveInfo world) {
        name = name(world);
        ask(new Sheet(Words.of("selectWorld.renameTitle"), "").body(38, (ui, x, y, w) -> name = ui.field("world+name", name, Words.of("selectWorld.enterName"), Icons.PENCIL, x, y, w, 38, 64))
                .answer(Words.of("selectWorld.renameButton"), Ui.Style.ACCENT, () -> !name.isBlank(), () -> {
                    minecraft.getWorldStorageSource().rename(world.getSaveName(), name.strip());
                    load();
                }).cancel().typing("world+name"));
    }

    private void delete(WorldSaveInfo world) {
        String called = "\u201c" + name(world) + "\u201d ";
        String text = Words.english() ? called + "and everything in it is gone for good. This can't be undone." : called + Words.say("selectWorld.deleteWarning");
        ask(new Sheet(Words.say("selectWorld.deleteQuestion"), text).answer(Words.of("selectWorld.deleteButton"), Ui.Style.DANGER, () -> {
            minecraft.getWorldStorageSource().flush();
            minecraft.getWorldStorageSource().delete(world.getSaveName());
            load();
        }).cancel());
    }
}
