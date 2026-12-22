package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.setting.Choice;

public final class Cps extends TextHud {
    public enum Buttons {
        BOTH("Left | right"), LEFT("Left only");

        private final String label;

        Buttons(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final Choice<Buttons> buttons = choice("buttons", "Buttons", Buttons.BOTH);
    private final ClickWindow left = new ClickWindow(), right = new ClickWindow();

    public Cps() {
        super("cps", "CPS", "Your clicks in the last second", Icons.MOUSE, Category.HUD, true, Spots.cps());
        keywords("clicks per second mouse clicker");
        styled();
    }

    @Override
    public void keyPressed(int code) {
        if (code == mc.options.attackKey.getKeyCode()) left.press(System.currentTimeMillis());
        else if (code == mc.options.useKey.getKeyCode()) right.press(System.currentTimeMillis());
    }

    @Override
    protected String value(boolean sample) {
        long now = System.currentTimeMillis();
        int l = sample ? 7 : left.count(now), r = sample ? 3 : right.count(now);
        return buttons.is(Buttons.LEFT) ? Integer.toString(l) : l + " | " + r;
    }

    @Override
    protected String label() {
        return "CPS";
    }
}
