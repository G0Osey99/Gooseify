package dev.gooseify.client.ui;

import dev.gooseify.client.config.Config;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.Hud;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.Place;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.util.Keys;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Drag HUDs around the real game. They line up with the screen and with each other. */
public final class HudEditor extends GooseScreen {
    private static final float SNAP = 6, EDGE = 8, HANDLE = 9, REMOVE = 9;

    /** What Undo puts back: where a HUD was, or that it was on the screen. */
    private record Step(HudModule hud, Place before, boolean removed) {
    }

    private final Screen back;
    private final Deque<Step> undo = new ArrayDeque<>();
    private HudModule selected, held, under;
    private float grabX, grabY;
    private boolean resizing;
    private Place before;
    private final List<Float> guidesX = new ArrayList<>(), guidesY = new ArrayList<>();

    public HudEditor(Screen back) {
        this.back = back;
    }

    @Override
    protected float scale() {
        return Hud.scale();
    }

    @Override
    protected void draw(Ui ui, float width, float height) {
        Canvas c = ui.c;
        c.rect(0, 0, width, height, 0x59000000);
        List<HudModule> huds = new ArrayList<>();
        for (HudModule hud : Modules.huds()) if (hud.onScreen() && hud.movable() && hud.layout(c, true)) huds.add(hud);

        float mx = c.localX(ui.mouseX), my = c.localY(ui.mouseY);
        guidesX.clear();
        guidesY.clear();
        boolean overBar = toolbarHit(ui, width, height);
        under = held != null || overBar ? null : find(huds, mx, my, width, height);

        if (held != null) move(mx, my, width, height, huds);
        if (held != null && ui.releasedNow()) {
            if (!same(before, held.place)) {
                undo.push(new Step(held, before, false));
                Config.changed();
            }
            held = null;
        } else if (under != null && ui.pressedAnywhere() && onRemove(under, mx, my, width, height)) {
            huds.remove(under);
            remove(under);
        } else if (held == null && ui.pressedAnywhere() && !overBar) {
            boolean onHandle = selected != null && huds.contains(selected) && onHandle(selected, mx, my, width, height);
            HudModule take = onHandle ? selected : under;
            selected = take;
            if (take != null) {
                held = take;
                resizing = onHandle;
                before = take.place.copy();
                grabX = mx - take.place.left(take.width(), width);
                grabY = my - take.place.top(take.height(), height);
            }
        }
        if (under != null && ui.wheel() != 0) {
            undo.push(new Step(under, under.place.copy(), false));
            resize(under, under.place.scale + Math.signum(ui.wheel()) * 0.05f, width, height);
            Config.changed();
        }

        for (HudModule hud : huds) {
            hud.layout(c, true);
            Hud.drawAt(c, hud, width, height, true);
            float x = hud.place.left(hud.width(), width), y = hud.place.top(hud.height(), height);
            float w = hud.width() * hud.place.scale, h = hud.height() * hud.place.scale;
            boolean mine = hud == selected || hud == held;
            c.border(x - 1, y - 1, w + 2, h + 2, 3, 1, mine ? Theme.accent() : hud == under ? 0x99EDEDED : 0x40EDEDED);
            if (mine) c.rect(x + w - HANDLE / 2, y + h - HANDLE / 2, HANDLE, HANDLE, 2, Theme.accent());
            if (ui.rightClicked(x, y, w, h)) {
                Menu.openAt(hud, this);
                return;
            }
        }
        if (held == null) for (HudModule hud : huds) if (hud == selected || hud == under) removeButton(ui, hud, mx, my, width, height);
        int line = Theme.alpha(Theme.accent(), 0.8f);
        for (float gx : guidesX) c.rect(gx, 0, 1 / c.scale(), height, line);
        for (float gy : guidesY) c.rect(0, gy, width, 1 / c.scale(), line);
        if (held != null) label(c, resizing ? Math.round(held.place.scale * 100) + "%" : held.name, held, width, height);
        else if (under != null) label(c, under.name, under, width, height);
        if (held == null) toolbar(ui, width, height, huds.isEmpty());
    }

    private void label(Canvas c, String text, HudModule hud, float width, float height) {
        float x = hud.place.left(hud.width(), width), y = hud.place.top(hud.height(), height);
        float w = c.width(text, 12, Weight.STRONG) + 14, at = y >= 29 ? y - 28 : y + hud.height() * hud.place.scale + 5;
        x = Math.min(x, width - w - 2);
        c.rect(x, at, w, 19, 5, Theme.WINDOW);
        c.text(text, x + 7, at + 9.5f, 12, Weight.STRONG, Theme.TEXT);
    }

    private static float removeX(HudModule hud, float width) {
        return Math.min(hud.place.left(hud.width(), width) + hud.width() * hud.place.scale, width - REMOVE - 1);
    }

    private static float removeY(HudModule hud, float height) {
        return Math.max(hud.place.top(hud.height(), height), REMOVE + 1);
    }

    private static boolean onRemove(HudModule hud, float mx, float my, float width, float height) {
        return Math.abs(mx - removeX(hud, width)) <= REMOVE && Math.abs(my - removeY(hud, height)) <= REMOVE;
    }

    private static void removeButton(Ui ui, HudModule hud, float mx, float my, float width, float height) {
        float x = removeX(hud, width), y = removeY(hud, height);
        boolean over = onRemove(hud, mx, my, width, height);
        ui.c.circle(x, y, REMOVE, over ? Theme.BAD : 0xFF4A4A4F);
        ui.c.circle(x, y, REMOVE - 1, over ? Theme.BAD : Theme.RAISED);
        ui.c.icon(Icons.X, x, y, 11, over ? Theme.ON_ACCENT : Theme.TEXT);
        if (over) ui.tip("remove+" + hud.id, hud.hasOwnSwitch() ? "Hide it. The mod stays on" : "Remove");
    }

    private void remove(HudModule hud) {
        undo.push(new Step(hud, hud.place.copy(), true));
        hud.setOnScreen(false);
        selected = under = null;
    }

    // --- The bar ---

    private static final float BAR_W = 456, BAR_H = 48;

    private float barX(float width) {
        return (width - BAR_W) / 2;
    }

    private float barY(float height) {
        return height * 0.62f;
    }

    private boolean toolbarHit(Ui ui, float width, float height) {
        return held == null && ui.hit(barX(width), barY(height), BAR_W, BAR_H);
    }

    private void toolbar(Ui ui, float width, float height, boolean empty) {
        Canvas c = ui.c;
        float x = barX(width), y = barY(height);
        c.rect(x - 1, y - 1, BAR_W + 2, BAR_H + 2, 11, Theme.HAIRLINE_STRONG);
        c.rect(x, y, BAR_W, BAR_H, 10, Theme.WINDOW);
        Step last = undo.peek();
        String hint = last != null && last.removed ? last.hud.name + (last.hud.hasOwnSwitch() ? " hidden" : " removed")
                : empty ? "No HUDs are on yet" : "Drag to move, scroll to resize";
        c.text(c.fit(hint, 222, 12.5f, Weight.MEDIUM), x + 14, y + BAR_H / 2, 12.5f, Theme.SOFT);
        float right = x + BAR_W - 8, by = y + 8;
        if (ui.button("done", "Done", right - 68, by, 68, 32, Ui.Style.ACCENT)) close();
        if (ui.button("mods", "Mods", Icons.LAYOUT_GRID, right - 164, by, 90, 32, Ui.Style.PLAIN, true)) minecraft.openScreen(new Menu(null));
        if (ui.iconButton("undo", Icons.UNDO_2, "Undo", right - 202, by, 32, undo.isEmpty() ? Theme.DISABLED : Theme.SOFT)) undo();
    }

    // --- Moving ---

    /** The HUD under the mouse. An x that shows counts as part of its HUD, though it sticks out. */
    private HudModule find(List<HudModule> huds, float mx, float my, float width, float height) {
        if (huds.contains(selected) && onRemove(selected, mx, my, width, height)) return selected;
        if (huds.contains(under) && onRemove(under, mx, my, width, height)) return under;
        HudModule found = null;
        for (HudModule hud : huds) if (contains(hud, mx, my, width, height)) found = hud;
        return found;
    }

    private static boolean contains(HudModule hud, float mx, float my, float width, float height) {
        float x = hud.place.left(hud.width(), width), y = hud.place.top(hud.height(), height);
        return mx >= x && my >= y && mx < x + hud.width() * hud.place.scale && my < y + hud.height() * hud.place.scale;
    }

    private static boolean onHandle(HudModule hud, float mx, float my, float width, float height) {
        float x = hud.place.left(hud.width(), width) + hud.width() * hud.place.scale;
        float y = hud.place.top(hud.height(), height) + hud.height() * hud.place.scale;
        return Math.abs(mx - x) <= HANDLE && Math.abs(my - y) <= HANDLE;
    }

    private static boolean same(Place a, Place b) {
        return a.column == b.column && a.row == b.row && a.x == b.x && a.y == b.y && a.scale == b.scale;
    }

    private void move(float mx, float my, float width, float height, List<HudModule> huds) {
        if (resizing) {
            float left = held.place.left(held.width(), width), top = held.place.top(held.height(), height);
            resizeFrom(held, Math.max((mx - left) / held.width(), (my - top) / held.height()), left, top, width, height);
            return;
        }
        float w = held.width() * held.place.scale, h = held.height() * held.place.scale;
        float x = mx - grabX, y = my - grabY;
        if (!isShiftDown()) {
            x = snap(x, w, width, true, huds, height);
            y = snap(y, h, height, false, huds, width);
        }
        held.place.moveTo(x, y, held.width(), held.height(), width, height);
    }

    /** Pulls to the screen's edges and middle, and to the other HUDs' edges and middles. Shift turns it off. */
    private float snap(float at, float size, float screen, boolean across, List<HudModule> huds, float otherScreen) {
        List<Float> lines = new ArrayList<>(List.of(EDGE, screen / 2, screen - EDGE));
        for (HudModule hud : huds) {
            if (hud == held) continue;
            float from = across ? hud.place.left(hud.width(), screen) : hud.place.top(hud.height(), screen);
            float length = (across ? hud.width() : hud.height()) * hud.place.scale;
            lines.add(from);
            lines.add(from + length / 2);
            lines.add(from + length);
            // A small even gap between stacked HUDs.
            lines.add(from - 4);
            lines.add(from + length + 4);
        }
        float best = SNAP, moved = at, guide = -1;
        for (float line : lines) {
            for (float part : new float[]{0, size / 2, size}) {
                float distance = Math.abs(at + part - line);
                if (distance < best) {
                    best = distance;
                    moved = line - part;
                    guide = line;
                }
            }
        }
        if (guide >= 0) (across ? guidesX : guidesY).add(guide);
        return moved;
    }

    private static void resize(HudModule hud, float scale, float width, float height) {
        resizeFrom(hud, scale, hud.place.left(hud.width(), width), hud.place.top(hud.height(), height), width, height);
    }

    private static void resizeFrom(HudModule hud, float scale, float left, float top, float width, float height) {
        hud.place.scale = Math.clamp(Math.round(scale * 20) / 20f, Place.MIN_SCALE, Place.MAX_SCALE);
        hud.place.moveTo(left, top, hud.width(), hud.height(), width, height);
    }

    private void undo() {
        Step step = undo.poll();
        if (step == null) return;
        if (step.removed) step.hud.setOnScreen(true);
        else step.hud.place.set(step.before);
        selected = step.hud;
        Config.changed();
    }

    @Override
    protected void keyPressed(char character, int key) {
        if (key == Keys.Z && isControlDown()) {
            undo();
            return;
        }
        if (selected != null && selected.onScreen() && held == null) {
            if (key == Keys.DELETE || key == Keys.BACK) {
                remove(selected);
                return;
            }
            float by = isShiftDown() ? 10 : 1, dx = 0, dy = 0;
            switch (key) {
                case Keys.LEFT -> dx = -by;
                case Keys.RIGHT -> dx = by;
                case Keys.UP -> dy = -by;
                case Keys.DOWN -> dy = by;
                default -> {
                }
            }
            if (dx != 0 || dy != 0) {
                float width = minecraft.width / scale(), height = minecraft.height / scale();
                undo.push(new Step(selected, selected.place.copy(), false));
                selected.place.moveTo(selected.place.left(selected.width(), width) + dx, selected.place.top(selected.height(), height) + dy,
                        selected.width(), selected.height(), width, height);
                Config.changed();
                return;
            }
        }
        super.keyPressed(character, key);
    }

    @Override
    protected void close() {
        minecraft.openScreen(back);
    }
}
