package dev.gooseify.client.ui;

import dev.gooseify.client.config.Config;
import dev.gooseify.client.util.Keys;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** A Minecraft screen drawn with our controls. Input is read every frame, not every tick, so nothing feels late. */
public abstract class GooseScreen extends Screen {
    protected final Ui ui = new Ui();
    private final long opened = System.nanoTime();
    /** Minecraft also hands a screen the key press that opened it, and its repeats while it's held. Those aren't for the screen. */
    private boolean drawn, pressed;
    private float scale;

    protected abstract void draw(Ui ui, float width, float height);

    /** Units to pixels for this screen. */
    protected abstract float scale();

    /** Seconds since it opened. */
    protected final float age() {
        return (System.nanoTime() - opened) / 1e9f;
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
            draw(ui, c.width() / scale, c.height() / scale);
            c.pop();
            ui.end(scale);
        } finally {
            c.end();
        }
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
        if (Keyboard.getEventKeyState()) keyPressed(Keyboard.getEventCharacter(), Keyboard.getEventKey());
        minecraft.handleGuiKeyBindings();
    }

    @Override
    protected void keyPressed(char character, int key) {
        if (ui.keyEvent(character, key)) return;
        if (key == Keys.ESCAPE) close();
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
}
