package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.util.Keys;
import dev.gooseify.client.util.Pointer;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Controls that are drawn and handled in one call, every frame: {@code if (ui.button(...)) doIt();}. An id names a
 * control so its animation, focus and drag survive from frame to frame.
 */
public final class Ui {
    public static final float ROW = 36, CONTROL = 28, BODY = 13.5f, SMALL = 12;

    public enum Style { PLAIN, ACCENT, QUIET, DANGER }

    private record Typed(char character, int key) {
    }

    /** Something drawn above the rest that takes the mouse while it's open. */
    private static final class Popup {
        final String id;
        final float x, y, w, h, scale;  // pixels
        final Runnable draw;
        boolean fresh = true;

        Popup(String id, float x, float y, float w, float h, float scale, Runnable draw) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.scale = scale;
            this.draw = draw;
        }
    }

    /** How far down one list is. */
    static final class Scroll {
        private float at, target, content, view;
    }

    public final Canvas c = Canvas.get();
    /** The mouse in pixels, from the top left. */
    public float mouseX, mouseY;
    private final boolean[] pressed = new boolean[8], released = new boolean[8];
    private int wheel;
    private final List<Typed> typed = new ArrayList<>();
    private final Map<String, Float> moving = new HashMap<>();
    private Map<String, Scroll> scrolls = new HashMap<>();
    private long lastFrame = System.nanoTime();
    private float dt;
    private String dragging, focused, capturing;
    private Consumer<Integer> captured;
    private int caret, anchor;
    /** How far the text in the focused field is moved left, so its end can be seen too. */
    private float shift;
    /** The fields drawn in this frame, for Tab, and which way it goes. */
    private final List<String> fields = new ArrayList<>();
    private int tab;
    /** A slider's number while it's typed, what it was before, and who wants it. */
    private String number, numberBefore;
    private Consumer<String> numberTyped;
    private Popup popup;
    private boolean inPopup;
    private boolean enabled = true, covered, entered;
    private String tip;
    private float tipX, tipY;
    private String hoverTipId;
    private long hoverSince;

    // --- Frame ---

    void begin(int screenHeight) {
        long now = System.nanoTime();
        dt = Math.min(0.1f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        mouseX = Pointer.x();
        mouseY = Pointer.y(screenHeight);
        tip = null;
        if (dragging != null && !Pointer.leftDown() && !released[0] && !pressed[0]) dragging = null;
    }

    void end(float scale) {
        if (popup != null) {
            Popup p = popup;
            inPopup = true;
            c.push(p.x, p.y, p.scale, 1);
            c.rect(-1, -1, p.w + 2, p.h + 2, 9, Theme.HAIRLINE_STRONG);
            c.rect(0, 0, p.w, p.h, 8, Theme.CARD);
            p.draw.run();
            boolean outside = !hit(0, 0, p.w, p.h);
            c.pop();
            inPopup = false;
            if (!p.fresh && pressed[0] && outside && popup == p && dragging == null) popup = null;
            p.fresh = false;
        } else if (pressed[0] && focused != null && !focusClicked) {
            blur();
        }
        if (tab != 0 && focused != null) {
            int at = fields.indexOf(focused);
            if (at < 0) blur();
            else if (fields.size() > 1) focusAll(fields.get(Math.floorMod(at + tab, fields.size())));
        }
        tab = 0;
        fields.clear();
        focusClicked = false;
        entered = false;
        if (tip != null) drawTip(scale);
        else hoverTipId = null;
        java.util.Arrays.fill(pressed, false);
        java.util.Arrays.fill(released, false);
        wheel = 0;
        typed.clear();
    }

    private boolean focusClicked;

    // --- Input, from the screen ---

    void mouseEvent(int button, boolean down, int scrolled) {
        if (button >= 0 && button < pressed.length) {
            if (down && capturing != null) {
                finishCapture(button - 100);
                return;
            }
            if (down) pressed[button] = true;
            else released[button] = true;
        }
        wheel += scrolled;
    }

    /** True if the interface used the key, so the screen shouldn't act on it. */
    boolean keyEvent(char character, int key) {
        if (capturing != null) {
            // Keys LWJGL doesn't know have no number, only a character. Minecraft counts those from 256.
            finishCapture(key == Keys.ESCAPE ? Key.NONE : key == 0 && character > 0 ? character + 256 : key);
            return true;
        }
        if (popup != null && key == Keys.ESCAPE) {
            popup = null;
            return true;
        }
        if (focused != null && key == Keys.ESCAPE) {
            focused = null;
            numberTyped = null;
            return true;
        }
        typed.add(new Typed(character, key));
        return focused != null;
    }

    private void finishCapture(int code) {
        Consumer<Integer> then = captured;
        capturing = null;
        captured = null;
        then.accept(code);
    }

    /** Whether a key box is waiting, so the next key isn't for anything else. */
    boolean capturing() {
        return capturing != null;
    }

    /** True in the frame Enter was pressed in a field. */
    public boolean entered() {
        return entered;
    }

    public boolean typing() {
        return focused != null || capturing != null;
    }

    /** Typing goes to the end of what this field has. */
    public void focus(String id) {
        blur();
        focused = id;
        // A button that did this was clicked outside of the field, which would leave it again.
        focusClicked = true;
        caret = anchor = Integer.MAX_VALUE;
        shift = 0;
    }

    /** Typing replaces what this field has. */
    public void focusAll(String id) {
        focus(id);
        anchor = 0;
    }

    /** Leaves the field. A number that was typed counts, as with Enter. */
    private void blur() {
        focused = null;
        Consumer<String> then = numberTyped;
        numberTyped = null;
        if (then != null && !number.equals(numberBefore)) then.accept(number);
    }

    /** Forgets the number that's typed next to this slider: it's set in another way now. */
    void dropNumber(String id) {
        if (!(id + "+number").equals(focused)) return;
        focused = null;
        numberTyped = null;
    }

    public boolean popupOpen() {
        return popup != null;
    }

    boolean popupOpen(String id) {
        return popup != null && popup.id.equals(id);
    }

    public void closePopup() {
        popup = null;
    }

    // --- Pointer ---

    /** Whether the mouse is over this rectangle and nothing is in the way. */
    public boolean hit(float x, float y, float w, float h) {
        if (popup != null && !inPopup || !enabled || covered) return false;
        float px = c.localX(mouseX), py = c.localY(mouseY);
        return px >= x && px < x + w && py >= y && py < y + h && c.inClip(mouseX, mouseY);
    }

    /** Dims what's drawn between {@code false} and {@code true}, and keeps the mouse off it. */
    public void enable(boolean on) {
        if (on == enabled) return;
        enabled = on;
        if (on) c.pop();
        else c.push(0, 0, 1, 0.45f);
    }

    /** Keeps the mouse and the keys off everything drawn while it's on, because something is over it. */
    void cover(boolean on) {
        covered = on;
    }

    /** Takes the caret out of any field. */
    void unfocus() {
        blur();
        capturing = null;
        popup = null;
    }

    public boolean clicked(float x, float y, float w, float h) {
        return pressed[0] && dragging == null && hit(x, y, w, h);
    }

    public boolean rightClicked(float x, float y, float w, float h) {
        return pressed[1] && hit(x, y, w, h);
    }

    public boolean pressedAnywhere() {
        return pressedAnywhere(0);
    }

    public boolean pressedAnywhere(int button) {
        return pressed[button] && popup == null && !covered;
    }

    public boolean releasedNow() {
        return released[0];
    }

    public int wheel() {
        return popup != null && !inPopup || covered ? 0 : wheel;
    }

    /** True from the press on this rectangle until the button is let go. */
    public boolean drag(String id, float x, float y, float w, float h) {
        if (clicked(x, y, w, h)) {
            dragging = id;
            return true;
        }
        boolean mine = id.equals(dragging);
        if (mine && released[0]) dragging = null;
        return mine;
    }

    /** Whatever is being dragged stays where it is. */
    void letGo() {
        dragging = null;
    }

    boolean dragging() {
        return dragging != null;
    }

    /** Moves a remembered value towards its target. Finishes in about the given time; at once under Reduce motion. */
    public float ease(String id, float target, float ms) {
        Float now = moving.get(id);
        if (now == null || Modules.GENERAL.reduceMotion.on()) {
            moving.put(id, target);
            return target;
        }
        float next = now + (target - now) * (1 - (float) Math.exp(-dt * 1000 / (ms / 4)));
        if (Math.abs(next - target) < 0.002f) next = target;
        moving.put(id, next);
        return next;
    }

    public float ease(String id, boolean on) {
        return ease(id, on ? 1 : 0, 140);
    }

    public void forget(String id) {
        moving.remove(id);
    }

    static float easeOut(float t) {
        float u = 1 - Math.clamp(t, 0f, 1f);
        return 1 - u * u * u;
    }

    // --- Controls ---

    public boolean button(String id, String label, float x, float y, float w, float h, Style style) {
        return button(id, label, (char) 0, x, y, w, h, style, true);
    }

    public float buttonWidth(String label, char icon) {
        return c.width(label, BODY, Weight.MEDIUM) + 28 + (icon != 0 ? 22 : 0);
    }

    public boolean button(String id, String label, char icon, float x, float y, float w, float h, Style style, boolean enabled) {
        boolean over = enabled && hit(x, y, w, h);
        float t = ease(id, over);
        int fill = switch (style) {
            case ACCENT -> Theme.mix(Theme.accent(), 0xFFFFFFFF, t * 0.18f);
            case PLAIN -> Theme.mix(Theme.RAISED, Theme.RAISED_HOVER, t);
            case QUIET -> Theme.alpha(Theme.RAISED, t);
            case DANGER -> Theme.mix(0xFF3A2020, 0xFF4A2626, t);
        };
        int ink = switch (style) {
            case ACCENT -> Theme.ON_ACCENT;
            case DANGER -> Theme.BAD;
            default -> Theme.TEXT;
        };
        c.push(0, 0, 1, enabled ? 1 : 0.45f);
        c.rect(x, y, w, h, 8, fill);
        Weight weight = style == Style.ACCENT ? Weight.STRONG : Weight.MEDIUM;
        // The icon, and the space after it if there's a label.
        float before = icon == 0 ? 0 : label.isEmpty() ? 15 : 22, at = x + (w - before - c.width(label, BODY, weight)) / 2;
        if (icon != 0) c.icon(icon, at + 7.5f, y + h / 2, 15, ink);
        c.text(label, at + before, y + h / 2, BODY, weight, ink);
        c.pop();
        return enabled && clicked(x, y, w, h);
    }

    /** A wide button with its label at the left. */
    boolean wideButton(String id, String label, char icon, float x, float y, float w, float h, boolean main) {
        float t = ease(id, hit(x, y, w, h));
        int fill = main ? Theme.mix(Theme.accent(), 0xFFFFFFFF, t * 0.18f) : Theme.mix(Theme.RAISED, Theme.RAISED_HOVER, t);
        int ink = main ? Theme.ON_ACCENT : Theme.TEXT;
        float size = main ? 15.5f : 14;
        Weight weight = main ? Weight.STRONG : Weight.MEDIUM;
        c.rect(x, y, w, h, 8, fill);
        c.icon(icon, x + 25, y + h / 2, 17, main ? ink : Theme.SOFT);
        c.text(c.fit(label, w - 58, size, weight), x + 46, y + h / 2, size, weight, ink);
        return clicked(x, y, w, h);
    }

    /** A square button with only an icon. Say what it does in the tip. */
    public boolean iconButton(String id, char icon, String hint, float x, float y, float size, int colour) {
        boolean over = hit(x, y, size, size);
        float t = ease(id, over);
        c.rect(x, y, size, size, 8, Theme.alpha(Theme.RAISED_HOVER, t));
        c.icon(icon, x + size / 2, y + size / 2, size * 0.55f, Theme.mix(colour, Theme.TEXT, t));
        if (over) tip(id, hint);
        return clicked(x, y, size, size);
    }

    public static final float SWITCH_W = 34, SWITCH_H = 20;

    /** The new value, which is the old one unless it was clicked. */
    public boolean toggle(String id, boolean on, float x, float y) {
        float t = ease(id, on);
        boolean over = hit(x, y, SWITCH_W, SWITCH_H);
        c.rect(x, y, SWITCH_W, SWITCH_H, SWITCH_H / 2, Theme.mix(over ? 0xFF45454A : 0xFF38383C, Theme.accent(), t));
        c.circle(x + 10 + t * (SWITCH_W - 20), y + SWITCH_H / 2, 7, Theme.mix(0xFFC8C8CC, Theme.ON_ACCENT, t));
        return clicked(x, y, SWITCH_W, SWITCH_H) != on;
    }

    /** The new position, from 0 to 1. Click or drag anywhere on it. */
    public float slider(String id, float at, float x, float y, float w) {
        float h = CONTROL;
        boolean held = drag(id, x - 6, y, w + 12, h);
        if (held) {
            at = Math.clamp((c.localX(mouseX) - x) / w, 0f, 1f);
            dropNumber(id);
        }
        float t = ease(id, held || hit(x - 6, y, w + 12, h));
        float mid = y + h / 2;
        c.rect(x, mid - 2, w, 4, 2, 0xFF38383C);
        c.rect(x, mid - 2, Math.max(4, w * at), 4, 2, Theme.accent());
        c.circle(x + w * at, mid, 6 + t, Theme.TEXT);
        return at;
    }

    /** A row of choices with one selected. Returns the selected index. */
    public int segments(String id, String[] labels, int selected, float x, float y, float w) {
        float h = CONTROL, each = (w - 4) / labels.length;
        c.rect(x, y, w, h, 8, Theme.SIDEBAR);
        c.border(x, y, w, h, 8, 1, Theme.HAIRLINE);
        float at = ease(id, selected, 160);
        c.rect(x + 2 + at * each, y + 2, each, h - 4, 6, Theme.RAISED_HOVER);
        int next = selected;
        for (int i = 0; i < labels.length; i++) {
            float sx = x + 2 + i * each;
            boolean over = hit(sx, y, each, h);
            int ink = i == selected ? Theme.TEXT : over ? Theme.TEXT : Theme.SOFT;
            c.centred(c.fit(labels[i], each - 8, SMALL, Weight.MEDIUM), sx + each / 2, y + h / 2, SMALL, Weight.MEDIUM, ink);
            if (clicked(sx, y, each, h)) next = i;
        }
        return next;
    }

    float chipWidth(String label) {
        return c.width(label, 13) + 24;
    }

    /** A pill used for filters. Returns true when clicked. */
    public boolean chip(String id, String label, boolean selected, float x, float y, float w, float h) {
        float on = ease(id + "+on", selected), over = ease(id, hit(x, y, w, h));
        c.rect(x, y, w, h, 8, Theme.mix(Theme.alpha(Theme.RAISED, over), Theme.RAISED_HOVER, on));
        c.centred(label, x + w / 2, y + h / 2, 13, Weight.MEDIUM, Theme.mix(Theme.mix(Theme.SOFT, Theme.TEXT, over), Theme.TEXT, on));
        return clicked(x, y, w, h);
    }

    /** Opens a list under the control; picking calls back with the index. */
    public void dropdown(String id, String[] labels, int selected, float x, float y, float w, Consumer<Integer> pick) {
        boolean open = popup != null && popup.id.equals(id);
        float t = ease(id, open || hit(x, y, w, CONTROL));
        c.rect(x, y, w, CONTROL, 8, Theme.mix(Theme.RAISED, Theme.RAISED_HOVER, t));
        c.text(c.fit(labels[selected], w - 36, BODY, Weight.MEDIUM), x + 10, y + CONTROL / 2, BODY, Theme.TEXT);
        c.icon(Icons.CHEVRON_DOWN, x + w - 15, y + CONTROL / 2, 14, Theme.MUTED);
        if (clicked(x, y, w, CONTROL)) {
            float itemH = 30, h = labels.length * itemH + 8;
            openPopup(id, x, y, w, CONTROL, w, h, () -> {
                for (int i = 0; i < labels.length; i++) {
                    float iy = 4 + i * itemH;
                    if (hit(4, iy, w - 8, itemH)) c.rect(4, iy, w - 8, itemH, 6, Theme.RAISED);
                    c.text(c.fit(labels[i], w - 44, BODY, Weight.MEDIUM), 14, iy + itemH / 2, BODY, Theme.TEXT);
                    if (i == selected) c.icon(Icons.CHECK, w - 18, iy + itemH / 2, 14, Theme.accent());
                    if (clicked(4, iy, w - 8, itemH)) {
                        popup = null;
                        pick.accept(i);
                        return;
                    }
                }
            });
        }
    }

    /** Opens a panel under (or above, or inside the screen beside) a control given in current units. */
    public void openPopup(String id, float x, float y, float w, float h, float popW, float popH, Runnable draw) {
        float scale = c.scale(), gap = 4 * scale;
        float px = mouseX - (c.localX(mouseX) - x) * scale, py = mouseY - (c.localY(mouseY) - y) * scale;
        float left = Math.clamp(px + w * scale - popW * scale, 8f, Math.max(8f, c.width() - popW * scale - 8));
        float below = py + h * scale + gap, above = py - popH * scale - gap;
        float top = below + popH * scale <= c.height() - 8 ? below : above >= 8 ? above : Math.max(8, c.height() - popH * scale - 8);
        popup = new Popup(id, left, top, popW, popH, scale, draw);
        blur();
    }

    // --- Text field ---

    public String field(String id, String text, String placeholder, char icon, float x, float y, float w, float h, int maxLength) {
        return field(id, text, placeholder, icon, x, y, w, h, maxLength, false);
    }

    public String field(String id, String text, String placeholder, char icon, float x, float y, float w, float h, int maxLength, boolean secret) {
        if (enabled && !covered && (popup == null || inPopup)) fields.add(id);
        return box(id, text, placeholder, icon, x, y, w, h, maxLength, secret);
    }

    private String box(String id, String text, String placeholder, char icon, float x, float y, float w, float h, int maxLength, boolean secret) {
        float left = icon != 0 ? x + 32 : x + 10, room = x + w - 10 - left;
        boolean pressed = clicked(x, y, w, h);
        if (pressed && !id.equals(focused)) focus(id);
        focusClicked |= pressed;
        boolean mine = id.equals(focused);
        if (drag(id, x, y, w, h) && mine) {
            // The caret goes where the mouse is, and takes what it passes with it.
            caret = under(secret ? "\u2022".repeat(text.length()) : text, c.localX(mouseX) - left + shift);
            if (pressed && !Screen.isShiftDown()) anchor = caret;
        }
        if (mine) text = edit(text, maxLength);
        float t = ease(id, mine);
        c.rect(x, y, w, h, 8, Theme.RAISED);
        c.border(x, y, w, h, 8, 1, Theme.mix(Theme.HAIRLINE, Theme.accent(), t));
        if (icon != 0) c.icon(icon, x + 17, y + h / 2, 15, Theme.MUTED);
        String shown = secret ? "\u2022".repeat(text.length()) : text;
        if (shown.isEmpty()) {
            c.text(c.fit(placeholder, room, BODY, Weight.MEDIUM), left, y + h / 2, BODY, Theme.MUTED);
        }
        c.clip(left - 1, y, room + 2, h);
        float caretX = mine ? c.width(shown.substring(0, Math.min(caret, shown.length())), BODY) : 0;
        if (mine) shift = Math.min(Math.clamp(shift, Math.max(0, caretX - room), caretX), Math.max(0, c.width(shown, BODY) - room));
        float by = mine ? shift : 0;
        if (mine && anchor != caret) {
            int from = Math.min(Math.min(caret, anchor), shown.length()), to = Math.min(Math.max(caret, anchor), shown.length());
            float a = c.width(shown.substring(0, from), BODY), b = c.width(shown.substring(0, to), BODY);
            c.rect(left - by + a, y + h / 2 - 9, b - a, 18, 2, Theme.alpha(Theme.accent(), 0.35f));
        }
        c.text(shown, left - by, y + h / 2, BODY, Theme.TEXT);
        if (mine && System.currentTimeMillis() / 530 % 2 == 0) c.rect(left - by + caretX, y + h / 2 - 8, 1.5f, 16, Theme.TEXT);
        c.unclip();
        return text;
    }

    /** Between which of these characters this is. */
    private int under(String text, float x) {
        int at = 0;
        float before = 0;
        while (at < text.length()) {
            float next = c.width(text.substring(0, at + 1), BODY);
            if (x < (before + next) / 2) break;
            before = next;
            at++;
        }
        return at;
    }

    /**
     * What a slider is set to, to click and type over. {@code plain} is only the number of it, or nothing if it's a word.
     * Enter, or a click somewhere else, gives {@code typed} what was typed. Escape doesn't.
     */
    public void number(String id, String shown, String plain, float x, float y, float w, Consumer<String> typed) {
        String mine = id + "+number";
        if (!mine.equals(focused)) {
            boolean over = hit(x, y, w, CONTROL);
            c.rect(x, y, w, CONTROL, 8, Theme.mix(Theme.RAISED, Theme.RAISED_HOVER, ease(mine + "+over", over)));
            c.centred(c.fit(shown, w - 10, 13, Weight.MEDIUM), x + w / 2, y + CONTROL / 2, 13, Weight.MEDIUM, over ? Theme.TEXT : Theme.SOFT);
            if (over) tip(mine, "Click to type it");
            if (!clicked(x, y, w, CONTROL)) return;
            focusAll(mine);
            focusClicked = true;
            number = numberBefore = plain;
            pressed[0] = false;
        }
        numberTyped = typed;
        number = box(mine, number, shown, (char) 0, x, y, w, CONTROL, 8, false);
        if (focused == null) blur();
    }

    private String edit(String text, int maxLength) {
        caret = Math.min(caret, text.length());
        anchor = Math.min(anchor, text.length());
        for (Typed t : typed) {
            boolean shift = Screen.isShiftDown(), command = Screen.isControlDown();
            int from = Math.min(caret, anchor), to = Math.max(caret, anchor);
            String insert = null;
            if (Screen.isSelectAll(t.key)) {
                anchor = 0;
                caret = text.length();
                continue;
            } else if (Screen.isCopy(t.key) || Screen.isCut(t.key)) {
                if (from != to) Screen.setClipboard(text.substring(from, to));
                if (Screen.isCopy(t.key)) continue;
                insert = "";
            } else if (Screen.isPaste(t.key)) {
                insert = Screen.getClipboard().replaceAll("\\p{Cntrl}", "");
            } else {
                switch (t.key) {
                    case Keys.BACK -> {
                        if (from == to) from = command ? wordStart(text, from) : Math.max(0, from - 1);
                        insert = "";
                    }
                    case Keys.DELETE -> {
                        if (from == to) to = Math.min(text.length(), to + 1);
                        insert = "";
                    }
                    case Keys.LEFT, Keys.RIGHT, Keys.HOME, Keys.END -> {
                        caret = switch (t.key) {
                            case Keys.LEFT -> Math.max(0, caret - 1);
                            case Keys.RIGHT -> Math.min(text.length(), caret + 1);
                            case Keys.HOME -> 0;
                            default -> text.length();
                        };
                        if (!shift) anchor = caret;
                    }
                    case Keys.RETURN, Keys.NUMPADENTER -> {
                        focused = null;
                        entered = numberTyped == null;
                        return text;
                    }
                    case Keys.TAB -> tab = shift ? -1 : 1;
                    default -> {
                        if (t.character >= ' ' && t.character != 127 && t.character != '\u00a7' && !command) insert = String.valueOf(t.character);
                    }
                }
            }
            if (insert != null) {
                int space = maxLength - (text.length() - (to - from));
                if (insert.length() > space) insert = insert.substring(0, Math.max(0, space));
                text = text.substring(0, from) + insert + text.substring(to);
                caret = anchor = from + insert.length();
            }
        }
        return text;
    }

    private static int wordStart(String text, int at) {
        while (at > 0 && text.charAt(at - 1) == ' ') at--;
        while (at > 0 && text.charAt(at - 1) != ' ') at--;
        return at;
    }

    /** Characters typed this frame while nothing had the focus, so a page can start searching. */
    public boolean startsTyping() {
        if (focused != null || popup != null || covered || Screen.isControlDown()) return false;
        for (Typed t : typed) if (t.character > ' ' && t.character != 127) return true;
        return false;
    }

    public boolean keyTyped(int key) {
        if (focused != null || covered) return false;
        for (Typed t : typed) if (t.key == key) return true;
        return false;
    }

    /** A box that waits for the next key or mouse button when clicked. Escape clears it. */
    public void keyBox(String id, int code, float x, float y, float w, Consumer<Integer> set) {
        keyBox(id, code, false, x, y, w, set);
    }

    /** In red when it clashes with another. */
    public void keyBox(String id, int code, boolean clash, float x, float y, float w, Consumer<Integer> set) {
        boolean waiting = id.equals(capturing);
        float t = ease(id, waiting || hit(x, y, w, CONTROL));
        c.rect(x, y, w, CONTROL, 8, Theme.mix(Theme.RAISED, Theme.RAISED_HOVER, t));
        if (waiting) c.border(x, y, w, CONTROL, 8, 1, Theme.accent());
        String label = waiting ? "Press a key" : Key.label(code);
        c.centred(c.fit(label, w - 12, BODY, Weight.MEDIUM), x + w / 2, y + CONTROL / 2, BODY, Weight.MEDIUM,
                waiting ? Theme.accent() : clash ? Theme.BAD : code == Key.NONE ? Theme.MUTED : Theme.TEXT);
        if (!waiting && clicked(x, y, w, CONTROL)) {
            capturing = id;
            captured = set;
            pressed[0] = false;
        }
    }

    // --- Scrolling ---

    /** Keeps how far down everything is in here, for the next time it's drawn by another of these. */
    void keepScrolls(Map<String, Scroll> places) {
        scrolls = places;
    }

    /** Clips to the area and moves what's drawn until {@link #endScroll}, which wants to know how tall it all was. */
    public void beginScroll(String id, float x, float y, float w, float h) {
        Scroll s = scrolls.computeIfAbsent(id, k -> new Scroll());
        s.view = h;
        float most = Math.max(0, s.content - h);
        if (hit(x, y, w, h) && wheel() != 0) s.target -= wheel() / 120f * 56;
        s.target = Math.clamp(s.target, 0f, most);
        s.at = Modules.GENERAL.reduceMotion.on() || Math.abs(s.target - s.at) < 0.3f ? s.target
                : s.at + (s.target - s.at) * (1 - (float) Math.exp(-dt * 22));
        c.clip(x, y, w, h);
        c.push(0, -Math.round(s.at * c.scale()) / c.scale(), 1, 1);
    }

    public void endScroll(String id, float x, float y, float w, float h, float content) {
        c.pop();
        c.unclip();
        Scroll s = scrolls.get(id);
        s.content = content;
        float most = content - h;
        if (most <= 1) return;
        float barH = Math.max(28, h * h / content), barY = y + (h - barH) * (s.at / most), barX = x + w - 5;
        boolean held = drag(id + "+bar", barX - 4, y, 10, h);
        if (held) s.target = Math.clamp((c.localY(mouseY) - y - barH / 2) / (h - barH), 0f, 1f) * most;
        c.rect(barX, barY, 3, barH, 1.5f, held ? Theme.SOFT : 0x40EDEDED);
    }

    /** Moves as little as it takes to show what's at this height in the scrolled content. */
    void scrollTo(String id, float y, float h) {
        Scroll s = scrolls.get(id);
        if (s != null) s.target = Math.clamp(s.target, y + h - s.view, Math.max(y + h - s.view, y));
    }

    /** Scrolls while the mouse is near the top or the bottom, for something being dragged. Call outside the scrolled content. */
    void scrollAtEdges(String id, float y, float h) {
        Scroll s = scrolls.get(id);
        if (s == null) return;
        float at = c.localY(mouseY) - y, edge = 40;
        float into = at < edge ? at - edge : at > h - edge ? at - h + edge : 0;
        s.target += Math.clamp(into / edge, -1f, 1f) * 700 * dt;
    }

    public void scrollToTop(String id) {
        scrolls.remove(id);
    }

    // --- Tips ---

    /** Shows a short hint once the mouse has rested on something. Call while it's hovered. */
    public void tip(String id, String text) {
        if (text == null || text.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (!id.equals(hoverTipId)) {
            hoverTipId = id;
            hoverSince = now;
        }
        tip = text;
        tipX = mouseX;
        tipY = mouseY;
    }

    private static final float TIP_W = 340, TIP_LINE = 17;

    private void drawTip(float s) {
        if (System.currentTimeMillis() - hoverSince < 450) return;
        c.push(0, 0, s, 1);
        List<String> lines = wrap(tip);
        float w = 0, h = lines.size() * TIP_LINE + 9;
        for (String line : lines) w = Math.max(w, c.width(line, SMALL) + 20);
        float x = Math.clamp(tipX / s - w / 2, 4f, Math.max(4f, c.width() / s - w - 4)), y = tipY / s + 20;
        if (y + h + 2 > c.height() / s) y = tipY / s - h - 8;
        c.rect(x - 1, y - 1, w + 2, h + 2, 7, Theme.HAIRLINE_STRONG);
        c.rect(x, y, w, h, 6, Theme.RAISED);
        for (int i = 0; i < lines.size(); i++) c.text(lines.get(i), x + 10, y + 13 + i * TIP_LINE, SMALL, Theme.TEXT);
        c.pop();
    }

    private List<String> wrap(String text) {
        return wrap(text, SMALL, TIP_W);
    }

    /** Lines no wider than this. Minecraft's colours go on in the next line, and a word that's too long is broken. */
    List<String> wrap(String text, float size, float width) {
        List<String> lines = new ArrayList<>();
        for (String part : text.split("\n")) {
            String line = "";
            for (String word : part.split(" ")) {
                String longer = line.isEmpty() ? word : line + " " + word;
                if (c.width(longer, size) <= width) {
                    line = longer;
                    continue;
                }
                if (!line.isEmpty()) {
                    lines.add(line);
                    word = codes(line) + word;
                }
                while (c.width(word, size) > width) {
                    int end = word.length() - 1;
                    while (end > 1 && c.width(word.substring(0, end), size) > width) end--;
                    lines.add(word.substring(0, end));
                    word = codes(word.substring(0, end)) + word.substring(end);
                }
                line = word;
            }
            lines.add(line);
        }
        return lines;
    }

    static String unformatted(String text) {
        return text.replaceAll("\u00a7.", "");
    }

    /** The colour codes still in force at the end of this. */
    static String codes(String text) {
        StringBuilder codes = new StringBuilder();
        for (int i = 0; i + 1 < text.length(); i++) {
            if (text.charAt(i) != '\u00a7') continue;
            char code = Character.toLowerCase(text.charAt(++i));
            // A colour ends bold and the like, and r ends everything.
            if (code < 'k' || code > 'o') codes.setLength(0);
            if (code != 'r') codes.append('\u00a7').append(code);
        }
        return codes.toString();
    }
}
