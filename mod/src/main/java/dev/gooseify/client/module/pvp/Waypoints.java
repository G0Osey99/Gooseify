package dev.gooseify.client.module.pvp;

import dev.gooseify.client.config.Config;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.replay.Playback;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.ui.Notices;
import dev.gooseify.client.util.Keys;
import dev.gooseify.client.util.Server;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.lang.ref.WeakReference;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Places the player marked, and only those. Each world keeps its own. */
public final class Waypoints extends Module {
    private static final String FILE = "waypoints.json";
    private static final float HEIGHT = 22, PAD = 8, SIZE = 13;
    /** Blocks. Someone standing at one doesn't need to be shown it. */
    private static final double NEAR = 3, FADE = 4;
    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);

    private final Key add = key("add", "Add one here", Keys.B).about("Where you stand. Rename and remove them on the Waypoints page");
    private final Toggle distance = toggle("distance", "Show how far", true);
    private final Toggle beam = toggle("beam", "Beam of light", true).about("Goes up from each, behind whatever is in front of it");
    private final Slider size = slider("size", "Label size", 100, 50, 150, 5).unit("%");
    private final Slider furthest = slider("furthest", "Hide beyond", 0, 0, 5000, 100).unit(" m").about("0 shows them however far they are");

    /** What's in the file, by place. Null until it's needed. */
    private Map<String, List<Waypoint>> saved;
    /** Hypixel has hundreds of worlds at one address, so there they last as long as the world does. */
    private final List<Waypoint> passing = new ArrayList<>();
    /** The world these two are for, since asking which it is takes too long for every frame. */
    private WeakReference<ClientWorld> world = new WeakReference<>(null);
    private List<Waypoint> kept = List.of();
    private final Projection projection = new Projection();
    private double eyeX, eyeY, eyeZ;
    private boolean seen;

    public Waypoints() {
        super("waypoints", "Waypoints", "Marks places to find again", Icons.FLAG, Category.UTILITY, false);
        keywords("marker beacon beam coordinates location base home");
    }

    // --- The list ---

    /** Those of the world the player is in. Empty outside of one. */
    public List<Waypoint> here() {
        if (mc.world == null || mc.player == null || Playback.on()) return List.of();
        if (mc.world != world.get()) {
            world = new WeakReference<>(mc.world);
            passing.clear();
            if (saved == null) saved = Waypoint.read(Config.read(FILE));
            kept = saved.computeIfAbsent(place(), p -> new ArrayList<>());
        }
        return keeps() ? kept : passing;
    }

    /** Whether they'll be there next time. */
    public boolean keeps() {
        return !Server.onHypixel();
    }

    private String place() {
        String world = mc.isSingleplayer() && mc.getServer() != null ? "world " + mc.getServer().getWorldSaveName() : "server " + Server.address();
        return world + " / " + mc.world.dimension.getId();
    }

    /** Null if there's no room for another. */
    public Waypoint addHere() {
        List<Waypoint> list = here();
        if (mc.world == null || Playback.on() || list.size() >= Waypoint.MOST) return null;
        int number = 1;
        while (named(list, "Waypoint " + number)) number++;
        Waypoint point = new Waypoint("Waypoint " + number, (int) Math.floor(mc.player.x), (int) Math.floor(mc.player.y + 0.01), (int) Math.floor(mc.player.z),
                Waypoint.COLOURS[(number - 1) % Waypoint.COLOURS.length]);
        list.add(point);
        changed();
        return point;
    }

    private static boolean named(List<Waypoint> list, String name) {
        for (Waypoint point : list) if (point.name.equals(name)) return true;
        return false;
    }

    public void remove(Waypoint point) {
        here().remove(point);
        changed();
    }

    /** One of them is different now. */
    public void changed() {
        if (saved != null && keeps()) Config.write(FILE, Waypoint.write(saved));
    }

    @Override
    public void keyPressed(int code) {
        if (!add.matches(code) || Playback.on()) return;
        Waypoint point = addHere();
        if (point == null) Notices.show(Notices.Kind.CAUTION, "No room for another", "A world can have " + Waypoint.MOST + " waypoints");
        else Notices.show(Icons.FLAG, point.colour, point.name + " added", point.x + ", " + point.y + ", " + point.z);
    }

    @Override
    public void worldChanged() {
        seen = false;
    }

    // --- In the world ---

    /** While the world is being drawn, which is when it's known where on the screen a place is. */
    public void render(float tickDelta) {
        seen = false;
        if (!active() || here().isEmpty()) return;
        Entity camera = mc.getCamera();
        eyeX = camera.prevX + (camera.x - camera.prevX) * tickDelta;
        eyeY = camera.prevY + (camera.y - camera.prevY) * tickDelta;
        eyeZ = camera.prevZ + (camera.z - camera.prevZ) * tickDelta;
        read(GL11.GL_MODELVIEW_MATRIX, projection.view);
        read(GL11.GL_PROJECTION_MATRIX, projection.lens);
        seen = true;
        if (beam.on()) beams();
    }

    private static void read(int which, float[] into) {
        MATRIX.clear();
        GlStateManager.getFloat(which, MATRIX);
        for (int i = 0; i < 16; i++) into[i] = MATRIX.get(i);
    }

    private void beams() {
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.disableTexture();
        GlStateManager.disableAlphaTest();
        GlStateManager.disableCull();
        GlStateManager.depthMask(false);
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_COLOR);
        double reach = mc.options.viewDistance * 16 * 0.9, eye = mc.getCamera().getEyeHeight();
        for (Waypoint point : here()) {
            double x = point.x + 0.5 - eyeX, z = point.z + 0.5 - eyeZ, away = Math.sqrt(x * x + z * z), fade = fade(point, away(point));
            if (fade <= 0 || away < 0.01) continue;
            // Nothing is drawn past the last chunks, so one further out is drawn closer and as much smaller.
            double near = Math.min(1, reach / away), half = Math.max(0.12, away * 0.0025) * near;
            double sideX = -z / away * half, sideZ = x / away * half;
            double low = eye + (point.y - eyeY - eye) * near, high = eye + (256 - eyeY - eye) * near;
            int r = point.colour >> 16 & 255, g = point.colour >> 8 & 255, b = point.colour & 255, a = (int) (110 * fade);
            x *= near;
            z *= near;
            buffer.vertex(x - sideX, low, z - sideZ).color(r, g, b, a).nextVertex();
            buffer.vertex(x + sideX, low, z + sideZ).color(r, g, b, a).nextVertex();
            buffer.vertex(x + sideX, high, z + sideZ).color(r, g, b, 0).nextVertex();
            buffer.vertex(x - sideX, high, z - sideZ).color(r, g, b, 0).nextVertex();
        }
        GlStateManager.shadeModel(GL11.GL_SMOOTH);
        tesselator.end();
        GlStateManager.shadeModel(GL11.GL_FLAT);
        GlStateManager.depthMask(true);
        GlStateManager.enableCull();
        GlStateManager.enableAlphaTest();
        GlStateManager.enableTexture();
        GlStateManager.disableBlend();
        GlStateManager.color4f(1, 1, 1, 1);
    }

    private double away(Waypoint point) {
        double x = point.x + 0.5 - eyeX, y = point.y - eyeY, z = point.z + 0.5 - eyeZ;
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** How much of it shows, from 0 to 1. */
    private double fade(Waypoint point, double away) {
        if (!point.shown || furthest.asInt() > 0 && away > furthest.asInt()) return 0;
        return Math.clamp((away - NEAR) / FADE, 0, 1);
    }

    // --- Over it ---

    /** Under the HUDs, in their units. */
    public void draw(Canvas c, float screenW, float screenH) {
        if (!seen || !active()) return;
        float scale = size.asFloat() / 100;
        for (Waypoint point : here()) {
            double away = away(point);
            float fade = (float) fade(point, away);
            if (fade <= 0 || !projection.find(point.x + 0.5 - eyeX, point.y + 1.5 - eyeY, point.z + 0.5 - eyeZ)) continue;
            String far = distance.on() ? point.away(away) : "";
            float nameW = c.width(point.name, SIZE, Weight.MEDIUM), farW = far.isEmpty() ? 0 : c.width(far, SIZE, Weight.MEDIUM) + 6;
            float w = PAD + 8 + 6 + nameW + farW + PAD, x = projection.x * screenW, y = projection.y * screenH;
            if (x < -w || x > screenW + w || y < -HEIGHT || y > screenH + HEIGHT) continue;
            c.push(x, y, scale, fade);
            c.push(-w / 2, -HEIGHT / 2, 1, 1);
            c.rect(0, 0, w, HEIGHT, 6, Theme.HUD_PANEL);
            c.circle(PAD + 4, HEIGHT / 2, 4, point.colour);
            c.text(point.name, PAD + 14, HEIGHT / 2, SIZE, Theme.TEXT);
            if (!far.isEmpty()) c.text(far, PAD + 14 + nameW + 6, HEIGHT / 2, SIZE, Theme.SOFT);
            c.pop();
            c.pop();
        }
    }
}
