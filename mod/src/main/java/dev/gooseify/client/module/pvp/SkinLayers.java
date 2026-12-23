package dev.gooseify.client.module.pvp;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.mixin.pvp.ModelBoxAccessor;
import dev.gooseify.client.mixin.pvp.ModelPartAccessor;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Slider;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.model.Box;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.Polygon;
import net.minecraft.client.render.model.Vertex;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.client.render.platform.MemoryTracker;
import net.minecraft.client.render.texture.Texture;
import net.minecraft.entity.Entity;

import java.awt.image.BufferedImage;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Function;

/** Hats, jackets, sleeves and trousers on skins as blocks that stand out, where Minecraft paints them on a box. */
public final class SkinLayers extends Module {
    /** Where each layer is on a skin, how big it is, and how far it stands out. No two that meet stand out as far, or they'd flicker. */
    public enum Layer {
        HAT(32, 0, 8, 8, 8, 0.75f),
        JACKET(16, 32, 8, 12, 4, 0.41f),
        LEFT_SLEEVE(48, 48, 4, 12, 4, 0.45f),
        RIGHT_SLEEVE(40, 32, 4, 12, 4, 0.45f),
        LEFT_TROUSERS(0, 48, 4, 12, 4, 0.37f),
        RIGHT_TROUSERS(0, 32, 4, 12, 4, 0.35f);

        final int u, v, width, height, depth;
        final float grow;

        Layer(int u, int v, int width, int height, int depth, float grow) {
            this.u = u;
            this.v = v;
            this.width = width;
            this.height = height;
            this.depth = depth;
            this.grow = grow;
        }
    }

    /** What a texture that may be a skin remembers. */
    public interface Holder {
        /** Null if this isn't a skin, or isn't here yet. */
        Skin gooseify$skin();
    }

    /** One skin's pixels, and its layers once somebody wearing it was close. */
    public static final class Skin {
        private static final int LAYERS = Layer.values().length;
        private final long[] rows;
        /** Slim arms come after the rest. */
        private final ModelPart[] parts = new ModelPart[LAYERS * 2];
        private final Object[] shapes = new Object[LAYERS * 2];
        private final boolean[] made = new boolean[LAYERS * 2];
        private PlayerModel model;
        private long used;

        private Skin(long[] rows) {
            this.rows = rows;
        }

        /** Null unless it's the size skins have. Other mods can give a player a bigger one. */
        public static Skin of(BufferedImage image) {
            if (image == null || image.getWidth() != SkinBlocks.SIZE || image.getHeight() != SkinBlocks.SIZE) return null;
            long[] rows = new long[SkinBlocks.SIZE];
            for (int v = 0; v < SkinBlocks.SIZE; v++) {
                // Minecraft leaves out what's fainter than this.
                for (int u = 0; u < SkinBlocks.SIZE; u++) if (image.getRGB(u, v) >>> 24 > 25) rows[v] |= 1L << u;
            }
            return new Skin(rows);
        }
    }

    private static final long KEEP = 30_000;

    private final Slider distance = slider("distance", "Up to", 16, 8, 64, 8).unit(" blocks").about("Players further away look as usual");

    private final List<Skin> live = new ArrayList<>();

    public SkinLayers() {
        super("skin-layers", "3D skins", "Hats, jackets and sleeves that stand out", Icons.PERSON_STANDING, Category.VISUAL, true);
        keywords("skin layers 3d hat jacket sleeves second outer overlay");
    }

    /** Draws a layer in place of Minecraft's box. False if Minecraft should do it. */
    public boolean draw(Layer layer, ModelPart usual, Entity entity, float scale) {
        if (!active() || !(entity instanceof ClientPlayerEntity player) || usual.boxes.size() != 1) return false;
        Entity camera = mc.getCamera();
        if (camera != null && entity.squaredDistanceTo(camera) > distance.get() * distance.get()) return false;
        Texture texture = mc.getTextureManager().get(player.getSkinTextureLocation());
        Skin skin = texture instanceof Holder holder ? holder.gooseify$skin() : null;
        if (skin == null) return false;
        if (!usual.visible || usual.invisible) return true;
        ModelPart part = part(skin, layer, usual.boxes.getFirst());
        if (part == null) return true;
        Model.copyRotation(usual, part);
        part.render(scale);
        return true;
    }

    /** Null if there's nothing on this layer. */
    private ModelPart part(Skin skin, Layer layer, Box usual) {
        skin.used = System.currentTimeMillis();
        int width = Math.round(usual.maxX - usual.minX);
        int index = layer.ordinal() + (width == layer.width ? 0 : Skin.LAYERS);
        if (skin.made[index]) return skin.parts[index];
        skin.made[index] = true;
        if (skin.model == null) {
            // Argentum blends a see-through layer only if it's one of a player model's own.
            skin.model = new PlayerModel(0, width != layer.width);
            live.add(skin);
        }
        List<SkinBlocks.Face> faces = SkinBlocks.of(skin.rows, layer.u, layer.v, width, layer.height, layer.depth,
                usual.minX, usual.minY, usual.minZ, layer.grow);
        if (faces.isEmpty()) return null;
        ModelPart part = new ModelPart(skin.model);
        Box box = new Box(part, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        ((ModelBoxAccessor) box).gooseify$setFaces(faces.stream().map(SkinLayers::polygon).toArray(Polygon[]::new));
        part.boxes.add(box);
        switch (layer) {
            case HAT -> skin.model.hat = part;
            case JACKET -> skin.model.jacket = part;
            case LEFT_SLEEVE -> skin.model.leftSleeve = part;
            case RIGHT_SLEEVE -> skin.model.rightSleeve = part;
            case LEFT_TROUSERS -> skin.model.leftPants = part;
            case RIGHT_TROUSERS -> skin.model.rightPants = part;
        }
        skin.shapes[index] = Shapes.give(part);
        return skin.parts[index] = part;
    }

    private static Polygon polygon(SkinBlocks.Face face) {
        float[] c = face.corners();
        Vertex[] corners = new Vertex[4];
        for (int i = 0; i < 4; i++) corners[i] = new Vertex(c[i * 5], c[i * 5 + 1], c[i * 5 + 2], c[i * 5 + 3], c[i * 5 + 4]);
        return new Polygon(corners);
    }

    @Override
    public void tick() {
        long now = System.currentTimeMillis();
        for (Iterator<Skin> skins = live.iterator(); skins.hasNext(); ) {
            Skin skin = skins.next();
            if (now - skin.used < KEEP) continue;
            forget(skin);
            skins.remove();
        }
    }

    @Override
    protected void onDisable() {
        live.forEach(SkinLayers::forget);
        live.clear();
    }

    private static void forget(Skin skin) {
        for (int i = 0; i < skin.parts.length; i++) {
            if (skin.parts[i] instanceof ModelPartAccessor part && part.gooseify$compiled()) MemoryTracker.releaseList(part.gooseify$list());
            if (skin.shapes[i] != null) Shapes.takeBack(skin.shapes[i]);
            skin.parts[i] = null;
            skin.shapes[i] = null;
            skin.made[i] = false;
        }
        skin.model = null;
    }

    /**
     * Argentum draws many players at once and keeps each shape on the graphics card. A shape of our own has to be given
     * to it, and taken back when nobody wears that skin any more. Without Argentum, Minecraft draws the part itself.
     */
    private static final class Shapes {
        private static MethodHandle create, setSource, release;

        static {
            try {
                Class<?> geometry = Class.forName("dev.rdh.argentum.api.render.instancing.ModelPartGeometry");
                create = find(geometry, "create", 2);
                setSource = find(geometry, "setSource", 2);
                release = find(geometry, "release", 1);
            } catch (ClassNotFoundException e) {
                Gooseify.LOG.debug("Argentum isn't here to draw skins");
            } catch (ReflectiveOperationException e) {
                Gooseify.LOG.warn("Argentum has changed, so skins are drawn without it", e);
                create = null;
            }
        }

        private static MethodHandle find(Class<?> in, String name, int parameters) throws ReflectiveOperationException {
            for (Method method : in.getMethods()) {
                if (method.getName().equals(name) && method.getParameterCount() == parameters) return MethodHandles.lookup().unreflect(method);
            }
            throw new NoSuchMethodException(name);
        }

        static Object give(ModelPart part) {
            if (create == null) return null;
            try {
                Object shape = create.invoke(part, 1f);
                Function<Object, Object> always = texture -> shape;
                setSource.invoke(part, always);
                return shape;
            } catch (Throwable e) {
                Gooseify.LOG.warn("Argentum didn't take a skin's layer", e);
                create = null;
                return null;
            }
        }

        static void takeBack(Object shape) {
            try {
                release.invoke(shape);
            } catch (Throwable e) {
                Gooseify.LOG.warn("Argentum didn't let go of a skin's layer", e);
            }
        }
    }
}
