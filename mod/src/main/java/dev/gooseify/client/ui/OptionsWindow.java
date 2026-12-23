package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.util.Keys;
import net.minecraft.client.gui.screen.Screen;

import java.util.List;

/** Minecraft's options, all in one window. It opens in place of its options screen and of every screen behind that. */
public final class OptionsWindow extends WindowScreen {
    public enum Tab { GAME, SOUNDS, CONTROLS, CHAT, SKIN, LANGUAGE, PACKS }

    private final Screen back;
    private final List<OptionPage> pages = List.of(new GamePage(this), new SoundsPage(), new ControlsPage(this), new ChatOptionsPage(),
            new SkinPage(), new LanguagePage(this), new PacksPage(this));
    private OptionPage current;

    OptionsWindow(Screen back, Tab first) {
        this.back = back;
        show(first);
    }

    public void show(Tab tab) {
        current = pages.get(tab.ordinal());
    }

    @Override
    public void tick() {
        super.tick();
        if (minecraft.screen == this) current.tick(ui);
    }

    /** As Minecraft's own do, so a world played alone waits. */
    @Override
    public boolean shouldPauseGame() {
        return true;
    }

    @Override
    protected void close() {
        leave(() -> minecraft.openScreen(back));
    }

    private void leave(Runnable next) {
        later(current.leaving(), () -> {
            current.leave();
            next.run();
        });
    }

    @Override
    public void removed() {
        super.removed();
        // Something else can open over it, when the server closes the connection for one.
        minecraft.options.save();
    }

    @Override
    protected void sidebar(Ui ui) {
        Canvas c = ui.c;
        c.icon(Icons.SETTINGS, 33, 32, 18, Theme.accent());
        c.text(c.fit(Words.of("options.title"), SIDEBAR - 64, 15, Weight.STRONG), 52, 32, 15, Weight.STRONG, Theme.TEXT);
        float y = 60;
        for (OptionPage page : pages) {
            if (navigate(ui, page.title(), page.icon(), page == current, y, 34, wordSize()) && page != current) leave(() -> current = page);
            y += 38;
            // Where Minecraft has it too, but it's a window of its own with a page for each of the mods it's from.
            if (page instanceof GamePage) {
                if (navigate(ui, Words.of("options.videoTitle"), Icons.MONITOR, false, y, 34, wordSize())) leave(() -> VideoScreen.open(this));
                y += 38;
            }
        }
        if (ui.button("done", Words.of("gui.done"), 12, H - 52, SIDEBAR - 24, 36, Ui.Style.PLAIN)) close();
    }

    @Override
    protected void page(Ui ui, float x, float y, float w, float h) {
        current.draw(ui, x, y, w, h);
    }

    @Override
    protected void keyPressed(char character, int key) {
        if (key == Keys.ESCAPE && !asking() && !ui.typing() && !ui.popupOpen() && current.clearSearch()) return;
        super.keyPressed(character, key);
    }
}
