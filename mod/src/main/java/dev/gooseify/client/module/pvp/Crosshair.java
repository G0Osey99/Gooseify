package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.Hud;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.Place;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.Server;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.entity.living.player.PlayerEntity;
import org.lwjgl.opengl.GL11;

/** Draws in place of Minecraft's crosshair. It's only a HUD for the preview in the menu: it can't be moved. */
public final class Crosshair extends HudModule {
    public enum Shape {
        CROSS("Cross"), T("T"), ARROW("Arrow"), DOT("Dot"), CIRCLE("Circle");

        private final String label;

        Shape(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static final int WHITE = 0xFFFFFFFF;

    private final Choice<Shape> shape = choice("shape", "Shape", Shape.CROSS);
    private final Slider length = slider("length", "Length", 6, 1, 20, 1).unit(" px").when(() -> hasArms() || shape.is(Shape.ARROW));
    private final Slider size = slider("size", "Size", 6, 2, 20, 1).unit(" px").when(() -> shape.is(Shape.CIRCLE));
    private final Slider gap = slider("gap", "Gap", 3, 0, 15, 1).unit(" px").when(this::hasArms);
    private final Slider thickness = slider("thickness", "Thickness", 2, 1, 8, 1).unit(" px");
    private final Toggle dot = toggle("dot", "Dot in the middle", false).when(this::canHaveDot);
    private final Toggle blend = toggle("blend", "Vanilla blending", false).group("Colour").about("Inverts whatever is behind it");
    private final Colour colour = colour("colour", "Colour", WHITE).group("Colour").when(() -> !blend.on());
    private final Toggle outline = toggle("outline", "Outline", true).group("Colour").when(() -> !blend.on());
    private final Colour outlineColour = colour("outline-colour", "Outline colour", 0xB3000000).group("Colour").when(() -> !blend.on() && outline.on());
    private final Toggle aiming = toggle("aiming", "Change on a player", false).group("Colour").when(() -> !blend.on())
            .about("When you can hit the player you're looking at. Off on Hypixel, which doesn't allow showing who's in range");
    private final Colour aimingColour = colour("aiming-colour", "Colour on a player", 0xFFE5484D).group("Colour").when(() -> !blend.on() && aiming.on());
    private final Toggle hideInThirdPerson = toggle("hide-third-person", "Hide in third person", true).group("When it shows");

    public Crosshair() {
        super("crosshair", "Crosshair", "A crosshair of your own", Icons.CROSSHAIR, Category.PVP, false, new Place(1, 1, 0, 0));
        keywords("aim reticle dot cross arrow triangle chevron");
    }

    @Override
    public boolean movable() {
        return false;
    }

    private boolean hasArms() {
        return shape.is(Shape.CROSS) || shape.is(Shape.T);
    }

    /** The arrow's tip is in the middle already. */
    private boolean canHaveDot() {
        return !shape.is(Shape.DOT) && !shape.is(Shape.ARROW);
    }

    private float reach() {
        float outer = switch (shape.get()) {
            case CROSS, T -> gap.asFloat() + length.asFloat() + thickness.asFloat() / 2;
            case ARROW -> length.asFloat() + thickness.asFloat();
            case DOT -> thickness.asFloat();
            case CIRCLE -> size.asFloat() + thickness.asFloat();
        };
        return (float) Math.ceil(outer) + 2;
    }

    // --- In the menu ---

    /** Never drawn with the other HUDs: it has to be under them, and blended, so the game's own crosshair call draws it. */
    @Override
    public boolean layout(Canvas c, boolean sample) {
        if (!sample) return false;
        width = height = reach() * 2;
        return true;
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        // Whole pixels here too. The arrow hangs from the middle, so it's lifted to look centred.
        float s = c.scale(), pixel = Math.max(1, Math.round(s)) / s;
        float x = c.localX(0), y = c.localY(0), middle = height / 2 - (shape.is(Shape.ARROW) ? length.asFloat() / 2 * pixel : 0);
        c.push(Math.round((width / 2 - x) * s) / s + x, Math.round((middle - y) * s) / s + y, pixel, 1);
        paint(c, blend.on() ? WHITE : colour.argb());
        c.pop();
    }

    // --- In the game ---

    /** In place of Minecraft's, which has set up its inverting blend and bound its icons. */
    public void render() {
        if (hideInThirdPerson.on() && mc.options.perspective > 0) return;
        if (blend.on()) {
            invert();
            return;
        }
        Canvas c = Canvas.get();
        c.begin();
        c.push(c.width() / 2, c.height() / 2, step(), 1);
        paint(c, onPlayer() ? aimingColour.argb() : colour.argb());
        c.pop();
        c.end();
        GlStateManager.enableBlend();
    }

    /**
     * Where the middle of whichever crosshair shows is, on a screen this wide or high, in pixels. Minecraft's own is half
     * a step of its GUI scale past the screen's middle, and so is one of ours that's an odd number of steps thick.
     */
    float middle(int screen) {
        if (!active()) {
            int step = new net.minecraft.client.render.Window(mc).getScale();
            return (Math.ceilDiv(screen, step) / 2 + 0.5f) * step;
        }
        boolean odd = !shape.is(Shape.CIRCLE) && thickness.asInt() % 2 != 0;
        return screen / 2 + (odd ? step() / 2f : 0);
    }

    /** Whole pixels, or the arms blur. */
    static int step() {
        return Math.max(1, Math.round(Hud.baseScale()));
    }

    /** Never says anything about a player who can't be seen. */
    private boolean onPlayer() {
        return aiming.on() && mc.targetEntity instanceof PlayerEntity player && !player.isInvisible() && !Server.onHypixel();
    }

    private interface Pen {
        void rect(float x, float y, float w, float h);
    }

    private void paint(Canvas c, int argb) {
        if (outline.on() && !blend.on()) {
            int edge = outlineColour.argb();
            if (shape.is(Shape.CIRCLE)) ring(c, 1, edge);
            if (shape.is(Shape.ARROW)) arrow((x, y, w, h) -> c.rect(x, y, w, h, edge), 1);
            else parts((x, y, w, h) -> c.rect(x - 1, y - 1, w + 2, h + 2, edge));
        }
        if (shape.is(Shape.CIRCLE)) ring(c, 0, argb);
        parts((x, y, w, h) -> c.rect(x, y, w, h, argb));
    }

    private void ring(Canvas c, float grow, int argb) {
        float r = size.asFloat() + thickness.asFloat() + grow;
        c.border(-r, -r, r * 2, r * 2, r, thickness.asFloat() + grow * 2, argb);
    }

    /** Every straight part, around 0, 0. */
    private void parts(Pen pen) {
        float t = thickness.asInt(), l = length.asInt(), g = gap.asInt();
        // An odd thickness can't be centred on a pixel's edge; Minecraft's crosshair leans the same way.
        float near = (float) -Math.floor(t / 2), far = near + t;
        if (hasArms()) {
            pen.rect(near - g - l, near, l, t);
            pen.rect(far + g, near, l, t);
            pen.rect(near, far + g, t, l);
            if (shape.is(Shape.CROSS)) pen.rect(near, near - g - l, t, l);
        }
        if (shape.is(Shape.ARROW)) arrow(pen, 0);
        if (shape.is(Shape.DOT) || dot.on() && canHaveDot()) pen.rect(near, near, t, t);
    }

    /**
     * Two sides down from a tip that is on the middle, a column of pixels at a time. No two columns overlap, so it can
     * be see-through. {@code grow} is for the outline.
     */
    private void arrow(Pen pen, int grow) {
        int t = thickness.asInt(), l = length.asInt();
        int tip = t % 2 == 0 ? 2 : 1, left = 1 - tip, top = -(t / 2);
        for (int out = 0; out <= l + grow; out++) {
            // The outline reaches a pixel past this column's own and its neighbours'.
            int from = Math.max(0, out - grow), to = 0;
            for (int near = from; near <= Math.min(l, out + grow); near++) to = Math.max(to, arrowEnd(near, t, l));
            float y = top + from - grow, h = to - from + grow * 2;
            if (out == 0) pen.rect(left, y, tip, h);
            else {
                pen.rect(left - out, y, 1, h);
                pen.rect(left + tip - 1 + out, y, 1, h);
            }
        }
    }

    /** Where a column ends, from the tip down: as deep as the side is thick, and cut square at the foot. */
    private static int arrowEnd(int out, int thickness, int length) {
        int deep = Math.round(thickness * 1.4142f);
        return Math.min(out + deep, Math.max(out, length * 2 - out) + 1);
    }

    private void invert() {
        int guiScale = new net.minecraft.client.render.Window(mc).getScale();
        GlStateManager.pushMatrix();
        GlStateManager.scalef(1f / guiScale, 1f / guiScale, 1);
        GlStateManager.translatef(mc.width / 2, mc.height / 2, 0);
        GlStateManager.scalef(step(), step(), 1);
        GlStateManager.disableTexture();
        GlStateManager.disableCull();
        BufferBuilder buffer = Tesselator.getInstance().getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_COLOR);
        parts((x, y, w, h) -> {
            corner(buffer, x, y);
            corner(buffer, x, y + h);
            corner(buffer, x + w, y + h);
            corner(buffer, x + w, y);
        });
        if (shape.is(Shape.CIRCLE)) circle(buffer);
        Tesselator.getInstance().end();
        GlStateManager.enableCull();
        GlStateManager.enableTexture();
        GlStateManager.popMatrix();
    }

    private void circle(BufferBuilder buffer) {
        float inner = size.asFloat(), outer = inner + thickness.asFloat();
        int steps = 48;
        for (int i = 0; i < steps; i++) {
            double a = Math.PI * 2 * i / steps, b = Math.PI * 2 * (i + 1) / steps;
            corner(buffer, Math.cos(a) * inner, Math.sin(a) * inner);
            corner(buffer, Math.cos(b) * inner, Math.sin(b) * inner);
            corner(buffer, Math.cos(b) * outer, Math.sin(b) * outer);
            corner(buffer, Math.cos(a) * outer, Math.sin(a) * outer);
        }
    }

    private static void corner(BufferBuilder buffer, double x, double y) {
        buffer.vertex(x, y, 0).color(255, 255, 255, 255).nextVertex();
    }
}
