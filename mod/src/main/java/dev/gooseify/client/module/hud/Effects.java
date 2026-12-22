package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.Steady;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.entity.living.effect.StatusEffect;
import net.minecraft.entity.living.effect.StatusEffectInstance;
import net.minecraft.resource.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class Effects extends HudModule {
    private static final Identifier SHEET = new Identifier("textures/gui/container/inventory.png");
    private static final float ROW = 22, ICON = 18, PAD = 6, GAP = 6, SPREAD = 14, SIZE = TextHud.SIZE;
    private static final Comparator<StatusEffectInstance> ORDER = Comparator.comparingInt(StatusEffectInstance::getId);

    /** Seconds is -1 for an effect without an end. */
    private record Row(int icon, String name, String time, int seconds) {
    }

    private static final List<Row> SAMPLE = List.of(new Row(0, "Speed II", "1:23", 83), new Row(4, "Strength", "0:08", 8), new Row(7, "Regeneration", "0:41", 41));

    private final Slider warn = slider("warn", "Warn before the end", 10, 0, 30, 1).unit(" s");
    private final Toggle hideInventory = toggle("hide-inventory", "Hide the inventory's own list", false)
            .about("The inventory then stays in the middle of the screen");

    private final Steady names = new Steady(), times = new Steady();
    private final List<StatusEffectInstance> sorted = new ArrayList<>();
    private List<Row> rows = List.of(), shown = List.of();

    public Effects() {
        super("potions", "Potion effects", "Active effects and time left", Icons.FLASK_CONICAL, Category.HUD, true, Spots.effects());
        keywords("status potion speed strength timer duration");
        styled();
    }

    public boolean hidesInventoryList() {
        return active() && hideInventory.on();
    }

    @Override
    public void tick() {
        var effects = mc.player.getStatusEffects();
        if (effects.isEmpty()) {
            rows = List.of();
            return;
        }
        sorted.clear();
        sorted.addAll(effects);
        sorted.sort(ORDER);
        List<Row> next = new ArrayList<>(sorted.size());
        for (StatusEffectInstance effect : sorted) {
            StatusEffect kind = StatusEffect.BY_ID[effect.getId()];
            if (kind == null) continue;
            int seconds = effect.isPermanent() ? -1 : effect.getDuration() / 20;
            next.add(new Row(kind.hasIcon() ? kind.getIconIndex() : -1, Words.effect(I18n.translate(effect.getName()), effect.getAmplifier()),
                    seconds < 0 ? "\u221e" : Words.time(seconds), seconds));
        }
        rows = next;
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        shown = sample ? SAMPLE : rows;
        if (shown.isEmpty()) return false;
        var weight = style().weight();
        float name = 0, time = 0;
        for (Row row : shown) {
            name = Math.max(name, c.width(row.name, SIZE, weight));
            time = Math.max(time, c.width(row.time, SIZE, weight));
        }
        if (!sample) {
            name = names.hold(name);
            time = times.hold(time);
        }
        width = PAD + ICON + GAP + name + SPREAD + time + PAD + 2;
        height = shown.size() * ROW + 4;
        return true;
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        HudStyle style = style();
        style.panel(c, 0, 0, width, height);
        float y = 2;
        for (Row row : shown) {
            if (row.icon >= 0) {
                float u = row.icon % 8 * 18, v = 198 + row.icon / 8 * 18;
                c.picture(SHEET, PAD, y + (ROW - ICON) / 2, ICON, ICON, u / 256, v / 256, (u + 18) / 256, (v + 18) / 256, 0, 0xFFFFFFFF);
            }
            y += ROW;
        }
        // Text after every icon, so the two textures are switched between once and not once a row.
        y = 2;
        for (Row row : shown) {
            float mid = y + ROW / 2;
            style.write(c, row.name, PAD + ICON + GAP, mid, SIZE, style.text.argb());
            style.write(c, row.time, width - PAD - 2 - c.width(row.time, SIZE, style.weight()), mid, SIZE, timeColour(row.seconds, style));
            y += ROW;
        }
    }

    private int timeColour(int seconds, HudStyle style) {
        if (seconds < 0 || seconds >= warn.asInt()) return style.label.argb();
        return seconds * 2 < warn.asInt() ? Theme.BAD : Theme.CAUTION;
    }
}
