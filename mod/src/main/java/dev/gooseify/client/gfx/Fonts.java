package dev.gooseify.client.gfx;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * Inter and Lucide, drawn into one texture at exactly the size they're shown, so text is never a scaled picture.
 * Glyphs are added the first time they're needed. Render thread only.
 */
public final class Fonts {
    public enum Weight { MEDIUM, STRONG }

    static final int ATLAS = 2048;
    static final FontRenderContext CONTEXT = new FontRenderContext(null, true, true);
    private static final Font MEDIUM = load("Inter-Medium.ttf");
    private static final Font STRONG = load("Inter-SemiBold.ttf");
    private static final Font ICONS = load("lucide.ttf");
    private static final Map<Integer, Face> FACES = new HashMap<>();
    private static int texture = -1;
    private static int penX = 1, penY = 1, rowHeight;
    private static int generation;

    private Fonts() {
    }

    private static Font load(String name) {
        try (InputStream in = Fonts.class.getResourceAsStream("/assets/gooseify/fonts/" + name)) {
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Exception e) {
            throw new IllegalStateException("Can't load the font " + name, e);
        }
    }

    /** One glyph's place in the texture and beside the pen, in pixels. */
    record Glyph(int x, int y, int w, int h, int left, int top, float advance) {
    }

    /** One weight at one pixel size. */
    public static final class Face {
        private final Font text, icons, fallback;
        private final Glyph[] latin = new Glyph[0x250];
        private final Map<Integer, Glyph> others = new HashMap<>();
        private final int made = generation;
        public final int px;
        /** Height of a capital, for centring text by how it looks rather than by its line box. */
        public final float capHeight;

        Face(Weight weight, int px) {
            this.px = px;
            text = (weight == Weight.STRONG ? STRONG : MEDIUM).deriveFont((float) px);
            // Lucide's artwork fills its box; a little larger than the text it sits beside looks level with it.
            icons = ICONS.deriveFont(px * 1.12f);
            fallback = new Font(Font.SANS_SERIF, weight == Weight.STRONG ? Font.BOLD : Font.PLAIN, px);
            capHeight = (float) text.createGlyphVector(CONTEXT, "H").getVisualBounds().getHeight();
        }

        Glyph glyph(int codePoint) {
            Glyph glyph = codePoint < latin.length ? latin[codePoint] : others.get(codePoint);
            if (glyph != null) return glyph;
            glyph = rasterise(codePoint);
            if (codePoint < latin.length) latin[codePoint] = glyph;
            else others.put(codePoint, glyph);
            return glyph;
        }

        private Glyph rasterise(int codePoint) {
            boolean icon = codePoint >= 0xE000 && codePoint < 0xF900;
            Font font = icon ? icons : text.canDisplay(codePoint) ? text : fallback;
            GlyphVector vector = font.createGlyphVector(CONTEXT, Character.toChars(codePoint));
            float advance = vector.getGlyphMetrics(0).getAdvance();
            Rectangle2D ink = vector.getVisualBounds();
            if (ink.isEmpty()) return new Glyph(0, 0, 0, 0, 0, 0, advance);
            int left = (int) Math.floor(ink.getX()) - 1, top = (int) Math.floor(ink.getY()) - 1;
            int w = (int) Math.ceil(ink.getMaxX()) + 1 - left, h = (int) Math.ceil(ink.getMaxY()) + 1 - top;
            BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_GRAY);
            Graphics2D g = image.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setColor(Color.WHITE);
            // As a filled outline: the same on macOS and Windows, with no system font smoothing in between.
            g.fill(vector.getOutline(-left, -top));
            g.dispose();
            int[] spot = place(w, h);
            upload(image, spot[0], spot[1], w, h);
            return new Glyph(spot[0], spot[1], w, h, left, top, advance);
        }
    }

    public static Face face(Weight weight, float size) {
        int px = Math.clamp(Math.round(size), 6, 160);
        int key = px << 1 | weight.ordinal();
        Face face = FACES.get(key);
        if (face == null || face.made != generation) FACES.put(key, face = new Face(weight, px));
        return face;
    }

    static Font icons() {
        return ICONS;
    }

    static int texture() {
        if (texture == -1) {
            texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_ALPHA8, ATLAS, ATLAS, 0, GL11.GL_ALPHA, GL11.GL_UNSIGNED_BYTE,
                    BufferUtils.createByteBuffer(ATLAS * ATLAS));
        }
        return texture;
    }

    private static int[] place(int w, int h) {
        if (penX + w + 1 > ATLAS) {
            penX = 1;
            penY += rowHeight + 1;
            rowHeight = 0;
        }
        if (penY + h + 1 > ATLAS) {
            // Full, after many window sizes: start over. What's already queued must be drawn first.
            Canvas.get().flush();
            penX = penY = 1;
            rowHeight = 0;
            generation++;
            FACES.clear();
        }
        int[] spot = {penX, penY};
        penX += w + 1;
        rowHeight = Math.max(rowHeight, h);
        return spot;
    }

    private static void upload(BufferedImage image, int x, int y, int w, int h) {
        byte[] pixels = ((DataBufferByte) image.getRaster().getDataBuffer()).getData();
        ByteBuffer buffer = BufferUtils.createByteBuffer(pixels.length);
        buffer.put(pixels).flip();
        Canvas.get().bindForUpload(texture());
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, w, h, GL11.GL_ALPHA, GL11.GL_UNSIGNED_BYTE, buffer);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
    }
}
