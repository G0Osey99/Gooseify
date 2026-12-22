package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.Steady;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;

public final class Coordinates extends HudModule {
    public enum Shape {
        STACKED("Stacked"), COMPACT("One line");

        private final String label;

        Shape(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static final float SIZE = TextHud.SIZE, PAD = TextHud.PADDING, LINE = 18, SPREAD = 12;

    private record Part(String label, String value) {
    }

    private final Choice<Shape> shape = choice("shape", "Layout", Shape.STACKED);
    private final Toggle facing = toggle("facing", "Direction you face", true);
    private final Toggle biome = toggle("biome", "Biome", false);
    private final Toggle chunk = toggle("chunk", "Chunk", false);

    private final Steady[] steady = {new Steady(), new Steady(), new Steady(), new Steady(), new Steady(), new Steady()};
    private List<Part> parts = List.of(), shown = List.of();
    private float labelWidth;

    public Coordinates() {
        super("coordinates", "Coordinates", "Where you are in the world", Icons.MAP_PIN, Category.HUD, false, Spots.coordinates());
        keywords("coords xyz position location biome chunk facing");
        styled();
    }

    @Override
    public void tick() {
        // A server can ask the game not to show positions on F3. That goes for this too.
        if (mc.player.hasReducedDebugInfo()) {
            parts = List.of();
            return;
        }
        BlockPos at = new BlockPos(mc.player.x, mc.player.getShape().minY, mc.player.z);
        parts = parts(at.getX(), at.getY(), at.getZ(), mc.player.yaw,
                biome.on() && mc.world.isChunkLoaded(at) ? mc.world.getBiome(at).name : null);
    }

    private List<Part> parts(int x, int y, int z, float yaw, String biomeName) {
        List<Part> list = new ArrayList<>(6);
        list.add(new Part("X", Integer.toString(x)));
        list.add(new Part("Y", Integer.toString(y)));
        list.add(new Part("Z", Integer.toString(z)));
        if (facing.on()) list.add(new Part("Facing", Words.compass(Words.heading(yaw))));
        if (biomeName != null) list.add(new Part("Biome", biomeName));
        if (chunk.on()) list.add(new Part("Chunk", (x >> 4) + ", " + (z >> 4)));
        return list;
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        shown = sample ? parts(128, 71, -342, 140, biome.on() ? "Plains" : null) : parts;
        if (shown.isEmpty()) return false;
        var weight = style().weight();
        boolean stacked = shape.is(Shape.STACKED);
        labelWidth = 0;
        float values = 0, across = 0;
        for (int i = 0; i < shown.size(); i++) {
            float label = c.width(shown.get(i).label, SIZE, weight), value = value(c, i, sample);
            labelWidth = Math.max(labelWidth, label);
            values = Math.max(values, value);
            across += label + TextHud.GAP + value + (i > 0 ? SPREAD : 0);
        }
        width = PAD * 2 + (stacked ? labelWidth + 8 + values : across);
        height = stacked ? shown.size() * LINE + 6 : TextHud.HEIGHT;
        return true;
    }

    private float value(Canvas c, int i, boolean sample) {
        float value = c.width(shown.get(i).value, SIZE, style().weight());
        return sample ? value : steady[i].hold(value);
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        HudStyle style = style();
        style.panel(c, 0, 0, width, height);
        boolean stacked = shape.is(Shape.STACKED);
        float x = PAD, y = stacked ? 3 + LINE / 2 : height / 2;
        for (int i = 0; i < shown.size(); i++) {
            Part part = shown.get(i);
            float label = c.width(part.label, SIZE, style.weight());
            style.write(c, part.label, x, y, SIZE, style.label.argb());
            style.write(c, part.value, x + (stacked ? labelWidth + 8 : label + TextHud.GAP), y, SIZE, style.text.argb());
            if (stacked) y += LINE;
            else x += label + TextHud.GAP + value(c, i, sample) + SPREAD;
        }
    }
}
