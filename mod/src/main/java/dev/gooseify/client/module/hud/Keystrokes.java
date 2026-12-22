package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import net.minecraft.client.options.GameOptions;
import net.minecraft.client.options.KeyBinding;
import org.lwjgl.input.Keyboard;

import java.util.function.Function;

/** The keys the player moves and fights with, as they have them bound. */
public final class Keystrokes extends HudModule {
    private static final float DOWN_TIME = 0.05f, UP_TIME = 0.14f;

    private final Toggle mouse = toggle("mouse", "Mouse buttons", true).group("Keys");
    private final Toggle cps = toggle("cps", "CPS on the mouse buttons", true).group("Keys").when(mouse::on);
    private final Toggle space = toggle("space", "Space bar", true).group("Keys");
    private final Slider size = slider("size", "Key size", 28, 20, 40, 1).unit(" px").group("Keys");
    private final Slider gap = slider("gap", "Gap", 4, 0, 8, 1).unit(" px").group("Keys");
    private final Colour pressed = colour("pressed", "Background", 0xE6EDEDED).group("Pressed keys");
    private final Colour pressedText = colour("pressed-text", "Text", Theme.WINDOW).group("Pressed keys");

    private final Cap forward = new Cap(o -> o.forwardKey, true), left = new Cap(o -> o.leftKey, false), back = new Cap(o -> o.backKey, false),
            right = new Cap(o -> o.rightKey, false), jump = new Cap(o -> o.jumpKey, false),
            attack = new Cap(o -> o.attackKey, true), use = new Cap(o -> o.useKey, false);
    private final ClickWindow attacks = new ClickWindow(), uses = new ClickWindow();
    private long lastDrawn;

    public Keystrokes() {
        super("keystrokes", "Keystrokes", "Lights up the keys you press", Icons.KEYBOARD, Category.HUD, true, Spots.keystrokes());
        keywords("wasd keys mouse buttons cps space jump");
        styled();
    }

    /** One key on the screen. */
    private static final class Cap {
        private final Function<GameOptions, KeyBinding> binding;
        private final boolean sampleDown;
        private int code = Integer.MIN_VALUE;
        private String name = "";
        private float down;

        Cap(Function<GameOptions, KeyBinding> binding, boolean sampleDown) {
            this.binding = binding;
            this.sampleDown = sampleDown;
        }

        int code() {
            return binding.apply(mc.options).getKeyCode();
        }

        String name() {
            int now = code();
            if (now != code) {
                code = now;
                name = Words.key(now, now <= 0 ? null : now < 256 ? Keyboard.getKeyName(now) : String.valueOf((char) (now - 256)).toUpperCase());
            }
            return name;
        }

        /** How far down it looks, moving towards where it is. */
        float move(boolean sample, float seconds) {
            // The preview can be on screen together with the real thing, so it leaves no trace.
            if (sample) return sampleDown ? 1 : 0;
            boolean is = binding.apply(mc.options).isPressed();
            if (Modules.GENERAL.reduceMotion.on()) down = is ? 1 : 0;
            else down = Math.clamp(down + (is ? seconds / DOWN_TIME : -seconds / UP_TIME), 0, 1);
            return down * (2 - down);
        }
    }

    @Override
    public void keyPressed(int code) {
        if (code == attack.code()) attacks.press(System.currentTimeMillis());
        else if (code == use.code()) uses.press(System.currentTimeMillis());
    }

    private float spaceHeight() {
        return Math.round(size.asFloat() * 0.5f);
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        float s = size.asFloat(), g = gap.asFloat();
        width = s * 3 + g * 2;
        height = s * 2 + g;
        if (mouse.on()) height += g + s;
        if (space.on()) height += g + spaceHeight();
        return true;
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        long time = System.nanoTime(), now = System.currentTimeMillis();
        float seconds = Math.min((time - lastDrawn) / 1e9f, 0.25f);
        if (!sample) lastDrawn = time;
        float s = size.asFloat(), step = s + gap.asFloat(), y = step * 2;
        cap(c, forward, forward.name(), step, 0, s, s, sample, seconds);
        cap(c, left, left.name(), 0, step, s, s, sample, seconds);
        cap(c, back, back.name(), step, step, s, s, sample, seconds);
        cap(c, right, right.name(), step * 2, step, s, s, sample, seconds);
        if (mouse.on()) {
            float half = (width - gap.asFloat()) / 2;
            cap(c, attack, clicks(attack, attacks, sample ? 7 : -1, now), 0, y, half, s, sample, seconds);
            cap(c, use, clicks(use, uses, sample ? 0 : -1, now), width - half, y, half, s, sample, seconds);
            y += step;
        }
        if (space.on()) cap(c, jump, null, 0, y, width, spaceHeight(), sample, seconds);
    }

    /** The button's name, or its CPS while it's being clicked. */
    private String clicks(Cap cap, ClickWindow window, int sample, long now) {
        int count = sample >= 0 ? sample : window.count(now);
        return cps.on() && count > 0 ? count + " CPS" : cap.name();
    }

    private void cap(Canvas c, Cap cap, String text, float x, float y, float w, float h, boolean sample, float seconds) {
        HudStyle style = style();
        float down = cap.move(sample, seconds);
        if (style.panel.on()) style.panel(c, x, y, w, h, Theme.mix(style.background.argb(), pressed.argb(), down));
        else c.rect(x, y, w, h, style.radius.asFloat(), Theme.alpha(pressed.argb(), down));
        int ink = Theme.mix(style.text.argb(), pressedText.argb(), down);
        if (text == null) {
            // The space bar's own mark.
            float barW = Math.round(w * 0.3f), barH = 2;
            c.rect(x + (w - barW) / 2, y + (h - barH) / 2, barW, barH, 1, ink);
            return;
        }
        float room = w - 6, textSize = Math.round(size.asFloat() * 0.46f);
        Weight weight = style.weight();
        float wide = c.width(text, textSize, weight);
        if (wide > room) {
            textSize = Math.max(6, textSize * room / wide);
            wide = c.width(text, textSize, weight);
        }
        float tx = x + (w - wide) / 2, ty = y + h / 2;
        // Dark text on a light key needs no shadow.
        if (down < 0.5f) style.write(c, text, tx, ty, textSize, ink);
        else c.text(text, tx, ty, textSize, weight, ink);
    }
}
