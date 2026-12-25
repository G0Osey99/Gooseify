package dev.gooseify.client.ui;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.config.Config;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.replay.Filming;
import dev.gooseify.client.util.Keys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.util.Utils;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** A Minecraft screen drawn with our controls. Input is read every frame, not every tick, so nothing feels late. */
public abstract class GooseScreen extends Screen {
    protected final Ui ui = new Ui();
    private final long opened = System.nanoTime();
    /** Minecraft also hands a screen the key press that opened it, and its repeats while it's held. Those aren't for the screen. */
    private boolean drawn, pressed;
    private float scale;
    private Sheet sheet;
    private Runnable later;
    private String busy;
    private boolean told;

    protected abstract void draw(Ui ui, float width, float height);

    /** Units to pixels for this screen. */
    protected abstract float scale();

    /** Seconds since it opened. */
    protected final float age() {
        return (System.nanoTime() - opened) / 1e9f;
    }

    /** Puts a question over this screen, which waits until it's answered. Null takes it away. */
    final void ask(Sheet question) {
        sheet = question;
        ui.unfocus();
    }

    /** The same, over the screen that's open now. For what's drawn on more than one. */
    static void askNow(Sheet question) {
        if (Minecraft.getInstance().screen instanceof GooseScreen screen) screen.ask(question);
    }

    final boolean asking() {
        return sheet != null;
    }

    /** Does this between two frames, where it's safe to leave a world or load textures again. */
    final void later(Runnable next) {
        later(null, next);
    }

    /** With a word on the screen first, for something that takes a while. */
    final void later(String saying, Runnable next) {
        later = next;
        busy = saying;
        told = false;
    }

    @Override
    public void tick() {
        if (later == null || busy != null && !told) return;
        Runnable next = later;
        later = null;
        busy = null;
        next.run();
    }

    @Override
    public void init() {
        drawn = pressed = false;
        Keyboard.enableRepeatEvents(true);
    }

    @Override
    public void removed() {
        Keyboard.enableRepeatEvents(false);
        Config.saveSoon();
    }

    @Override
    public final void render(int mouseX, int mouseY, float tickDelta) {
        drawn = true;
        handleInputs();
        if (minecraft.screen != this) return;
        ui.begin(minecraft.height);
        var c = ui.c;
        c.begin();
        // Not during a drag: a slider that sets the size would slide away from under the mouse, and back, and away.
        if (!ui.dragging()) scale = scale();
        c.push(0, 0, scale, 1);
        try {
            // The click that opens a question isn't also an answer to it.
            Sheet over = sheet;
            ui.cover(over != null);
            draw(ui, c.width() / scale, c.height() / scale);
            ui.cover(false);
            if (over != null) over.draw(this, ui, c.width() / scale, c.height() / scale);
            if (busy != null) busy(c, c.width() / scale, c.height() / scale);
            c.pop();
            ui.end(scale);
        } finally {
            c.end();
        }
    }

    private void busy(Canvas c, float width, float height) {
        float w = c.width(busy, 14, Weight.STRONG) + 48, h = 48, x = (width - w) / 2, y = (height - h) / 2;
        c.rect(0, 0, width, height, Theme.SCRIM);
        c.rect(x - 1, y - 1, w + 2, h + 2, 11, Theme.HAIRLINE_STRONG);
        c.rect(x, y, w, h, 10, Theme.CARD);
        c.centred(busy, width / 2, height / 2, 14, Weight.STRONG, Theme.TEXT);
        told = true;
    }

    @Override
    public final void handleMouse() {
        ui.mouseEvent(Mouse.getEventButton(), Mouse.getEventButtonState(), Mouse.getEventDWheel());
    }

    @Override
    public void handleKeyboard() {
        if (!drawn) return;
        pressed |= Keyboard.getEventKeyState() && !Keyboard.isRepeatEvent();
        if (!pressed) return;
        // Held a little too long, it would close this, then what's behind it, and so on.
        if (Keyboard.getEventKey() == Keys.ESCAPE && Keyboard.isRepeatEvent()) return;
        boolean choosing = ui.capturing();
        if (Keyboard.getEventKeyState()) keyPressed(Keyboard.getEventCharacter(), Keyboard.getEventKey());
        // A key picked for screenshots shouldn't take one, and full screen changes the size of what a clip is drawn into.
        if (!choosing && !Filming.on()) minecraft.handleGuiKeyBindings();
    }

    @Override
    protected void keyPressed(char character, int key) {
        // One Escape takes a question away, even from inside a field.
        boolean out = sheet != null && key == Keys.ESCAPE && !ui.capturing() && !ui.popupOpen();
        if (!out && ui.keyEvent(character, key)) return;
        if (sheet != null) sheet.keyPressed(this, key);
        else if (key == Keys.ESCAPE) close();
    }

    protected void close() {
        minecraft.openScreen(null);
    }

    /** For the test harness, which works in the units Minecraft uses for its own screens. */
    @Override
    protected void mouseClicked(int x, int y, int button) {
        ui.mouseEvent(button, true, 0);
    }

    @Override
    protected void mouseReleased(int x, int y, int button) {
        ui.mouseEvent(button, false, 0);
    }

    /** For the test harness. */
    public final void testScroll(int amount) {
        ui.mouseEvent(-1, false, amount);
    }

    @Override
    public boolean shouldPauseGame() {
        return false;
    }

    /** In Finder, Explorer or whatever there is. */
    public static void openFolder(Path folder) {
        String path = folder.toAbsolutePath().toString();
        if (!open(path, "explorer.exe")) Notices.show(Notices.Kind.BAD, "Can't open the folder", path);
    }

    /** In the browser. Only for our own addresses: one from a server has to be shown to the player first. */
    static void openLink(String address) {
        if (!open(address, "rundll32.exe", "url.dll,FileProtocolHandler")) Notices.show(Notices.Kind.BAD, "Can't open your browser", address);
    }

    private static boolean open(String what, String... onWindows) {
        List<String> command = new ArrayList<>(switch (Utils.getOS()) {
            case MACOS -> List.of("/usr/bin/open");
            case WINDOWS -> List.of(onWindows);
            default -> List.of("xdg-open");
        });
        command.add(what);
        try {
            new ProcessBuilder(command).start();
            return true;
        } catch (IOException e) {
            Gooseify.LOG.warn("Can't open {}", what, e);
            return false;
        }
    }
}
