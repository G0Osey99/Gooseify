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
        CROSS("Cross"), T("T"), DOT("Dot"), CIRCLE("Circle");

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
    private final Slider length = slider("length", "Length", 6, 1, 20, 1).unit(" px").when(this::hasArms);
    private final Slider size = slider("size", "Size", 6, 2, 20, 1).unit(" px").when(() -> shape.is(Shape.CIRCLE));
    private final Slider gap = slider("gap", "Gap", 3, 0, 15, 1).unit(" px").when(this::hasArms);
    private final Slider thickness = slider("thickness", "Thickness", 2, 1, 8, 1).unit(" px");
    private final Toggle dot = toggle("dot", "Dot in the middle", false).when(() -> !shape.is(Shape.DOT));
    private final Toggle blend = toggle("blend", "Vanilla blending", false).group("Colour").about("Inverts whatever is behind it");
    private final Colour colour = colour("colour", "Colour", WHITE).group("Colour").when(() -> !blend.on());
    private final Toggle outline = toggle("outline", "Outline", true).group("Colour").when(() -> !blend.on());
    private final Colour outlineColour = colour("outline-colour", "Outline colour", 0xB3000000).group("Colour").when(() -> !blend.on() && outline.on());
    private final Toggle aiming = toggle("aiming", "Change on a player", false).group("Colour").when(() -> !blend.on())
            .about("When you can hit the player you're looking at. Off on Hypixel, which hasn't said it's allowed");
    private final Colour aimingColour = colour("aiming-colour", "Colour on a player", 0xFFE5484D).group("Colour").when(() -> !blend.on() && aiming.on());
    private final Toggle hideInThirdPerson = toggle("hide-third-person", "Hide in third person", true).group("When it shows");

    public Crosshair() {
        super("crosshair", "Crosshair", "A crosshair of your own", Icons.CROSSHAIR, Category.PVP, false, new Place(1, 1, 0, 0));
        keywords("aim reticle dot cross");
    }

    @Override
    public boolean movable() {
        return false;
    }

    private boolean hasArms() {
        return shape.is(Shape.CROSS) || shape.is(Shape.T);
    }

    private float reach() {
        float outer = switch (shape.get()) {
            case CROSS, T -> gap.asFloat() + length.asFloat() + thickness.asFloat() / 2;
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
        c.push(width / 2, height / 2, 1, 1);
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
        // Whole pixels, or the arms blur.
        c.push(c.width() / 2, c.height() / 2, Math.max(1, Math.round(Hud.baseScale())), 1);
        paint(c, onPlayer() ? aimingColour.argb() : colour.argb());
        c.pop();
        c.end();
        GlStateManager.enableBlend();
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
            parts((x, y, w, h) -> c.rect(x - 1, y - 1, w + 2, h + 2, edge));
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
        if (shape.is(Shape.DOT) || dot.on()) pen.rect(near, near, t, t);
    }

    private void invert() {
        int guiScale = new net.minecraft.client.render.Window(mc).getScale();
        GlStateManager.pushMatrix();
        GlStateManager.scalef(1f / guiScale, 1f / guiScale, 1);
        GlStateManager.translatef(mc.width / 2, mc.height / 2, 0);
        float scale = Math.max(1, Math.round(Hud.baseScale()));
        GlStateManager.scalef(scale, scale, 1);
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
