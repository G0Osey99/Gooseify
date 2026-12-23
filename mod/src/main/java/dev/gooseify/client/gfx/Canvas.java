package dev.gooseify.client.gfx;

import dev.gooseify.client.gfx.Fonts.Face;
import dev.gooseify.client.gfx.Fonts.Glyph;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.util.Names;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.platform.Lighting;
import net.minecraft.item.ItemStack;
import net.minecraft.resource.Identifier;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;

import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Draws the client's interface: rounded rectangles, borders, text, icons and pictures, gathered into as few draw
 * calls as possible. Between {@link #begin} and {@link #end}, on the render thread.
 *
 * <p>Coordinates are in units. One unit is one pixel until {@link #push} sets a scale; text is then drawn at its
 * real pixel size, so it stays sharp at any scale.
 */
public final class Canvas {
    private static final Canvas INSTANCE = new Canvas();
    private static final int STRIDE = 48;  // 11 floats and a colour
    private static final float SHAPE = 0, GLYPH = 1, PICTURE = 2;

    private record Frame(float x, float y, float scale, float alpha) {
    }

    private record Clip(int x0, int y0, int x1, int y1) {
    }

    private final Deque<Frame> frames = new ArrayDeque<>();
    private final Deque<Clip> clips = new ArrayDeque<>();
    private ByteBuffer vertices = BufferUtils.createByteBuffer(STRIDE * 4 * 2048);
    private int program, vbo, uScreen, texture;
    private int width, height;
    private boolean drawing;
    private float ox, oy, scale = 1, alpha = 1;

    private Canvas() {
    }

    public static Canvas get() {
        return INSTANCE;
    }

    // --- Frame ---

    public void begin() {
        if (drawing) throw new IllegalStateException("Canvas.begin twice");
        Minecraft mc = Minecraft.getInstance();
        width = mc.width;
        height = mc.height;
        if (program == 0) create();
        drawing = true;
        ox = oy = 0;
        scale = alpha = 1;
        frames.clear();
        clips.clear();
        texture = 0;
        state();
    }

    public void end() {
        flush();
        drawing = false;
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GlStateManager.bindTexture(0);
        GlStateManager.enableTexture();
        GlStateManager.enableAlphaTest();
        GlStateManager.enableDepthTest();
        GlStateManager.enableCull();
        GlStateManager.color4f(1, 1, 1, 1);
    }

    private void state() {
        GlStateManager.activeTexture(GL13.GL_TEXTURE0);
        GlStateManager.disableLighting();
        GlStateManager.disableFog();
        GlStateManager.disableDepthTest();
        GlStateManager.disableAlphaTest();
        GlStateManager.disableCull();
        GlStateManager.enableTexture();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public float scale() {
        return scale;
    }

    /** A point in pixels, in the units being drawn with now. */
    public float localX(float px) {
        return (px - ox) / scale;
    }

    public float localY(float py) {
        return (py - oy) / scale;
    }

    /** Whether a point in pixels is inside what's being clipped to. */
    public boolean inClip(float px, float py) {
        Clip clip = clips.peek();
        return clip == null || px >= clip.x0 && px < clip.x1 && py >= clip.y0 && py < clip.y1;
    }

    public boolean isDrawing() {
        return drawing;
    }

    /** Whether any of this strip of a scrolled list can be seen. Items are slow to draw. */
    public boolean showing(float y, float h) {
        Clip clip = clips.peek();
        float y0 = oy + y * scale, y1 = oy + (y + h) * scale;
        return clip == null ? y1 > 0 && y0 < height : y1 > clip.y0 && y0 < clip.y1;
    }

    // --- Transform, opacity, clipping ---

    /** Moves the origin to x, y (in current units) and multiplies the scale and opacity. Undone by {@link #pop}. */
    public void push(float x, float y, float scaleBy, float alphaBy) {
        frames.push(new Frame(ox, oy, scale, alpha));
        ox += x * scale;
        oy += y * scale;
        scale *= scaleBy;
        alpha *= alphaBy;
    }

    public void pop() {
        Frame frame = frames.pop();
        ox = frame.x;
        oy = frame.y;
        scale = frame.scale;
        alpha = frame.alpha;
    }

    /** Draws only inside this rectangle (and the ones around it) until {@link #unclip}. */
    public void clip(float x, float y, float w, float h) {
        flush();
        int x0 = Math.round(ox + x * scale), y0 = Math.round(oy + y * scale);
        int x1 = Math.round(ox + (x + w) * scale), y1 = Math.round(oy + (y + h) * scale);
        Clip outer = clips.peek();
        if (outer != null) {
            x0 = Math.max(x0, outer.x0);
            y0 = Math.max(y0, outer.y0);
            x1 = Math.min(x1, outer.x1);
            y1 = Math.min(y1, outer.y1);
        }
        clips.push(new Clip(x0, y0, Math.max(x0, x1), Math.max(y0, y1)));
        scissor();
    }

    public void unclip() {
        flush();
        clips.pop();
        scissor();
    }

    private void scissor() {
        Clip clip = clips.peek();
        if (clip == null) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        } else {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(clip.x0, height - clip.y1, clip.x1 - clip.x0, clip.y1 - clip.y0);
        }
    }

    // --- Shapes ---

    public void rect(float x, float y, float w, float h, int argb) {
        rect(x, y, w, h, 0, argb);
    }

    public void rect(float x, float y, float w, float h, float radius, int argb) {
        shape(x, y, w, h, radius, 0, argb, argb);
    }

    /** Top colour to bottom colour. For colour pickers and the like; panels are flat. */
    public void gradient(float x, float y, float w, float h, float radius, int top, int bottom) {
        shape(x, y, w, h, radius, 0, top, bottom);
    }

    /** Left colour to right colour. */
    public void gradientAcross(float x, float y, float w, float h, float radius, int left, int right) {
        shape(x, y, w, h, radius, 0, left, right, right, left);
    }

    /** A line inside the rectangle's edge, at least one pixel wide. */
    public void border(float x, float y, float w, float h, float radius, float thickness, int argb) {
        shape(x, y, w, h, radius, Math.max(1, Math.round(thickness * scale)), argb, argb);
    }

    /** A one-pixel line across. */
    public void hairline(float x, float y, float w, int argb) {
        rect(x, y, w, 1 / scale, 0, argb);
    }

    public void circle(float cx, float cy, float r, int argb) {
        shape(cx - r, cy - r, r * 2, r * 2, r, 0, argb, argb);
    }

    private void shape(float x, float y, float w, float h, float radius, float stroke, int top, int bottom) {
        shape(x, y, w, h, radius, stroke, top, top, bottom, bottom);
    }

    /** Corner colours clockwise from the top left. */
    private void shape(float x, float y, float w, float h, float radius, float stroke, int tl, int tr, int br, int bl) {
        if (alpha <= 0 || (tl | tr | br | bl) >>> 24 == 0) return;
        float x0 = Math.round(ox + x * scale), y0 = Math.round(oy + y * scale);
        float x1 = Math.round(ox + (x + w) * scale), y1 = Math.round(oy + (y + h) * scale);
        if (x1 <= x0 || y1 <= y0) return;
        float hw = (x1 - x0) / 2, hh = (y1 - y0) / 2;
        float r = Math.min(radius * scale, Math.min(hw, hh));
        room(texture == 0 ? Fonts.texture() : texture);
        vertex(x0, y0, -hw, -hh, hw, hh, r, stroke, 0, 0, SHAPE, fade(tl));
        vertex(x1, y0, hw, -hh, hw, hh, r, stroke, 0, 0, SHAPE, fade(tr));
        vertex(x1, y1, hw, hh, hw, hh, r, stroke, 0, 0, SHAPE, fade(br));
        vertex(x0, y1, -hw, hh, hw, hh, r, stroke, 0, 0, SHAPE, fade(bl));
    }

    /** Part of a texture (u and v from 0 to 1), tinted, with rounded corners. */
    public void picture(Identifier id, float x, float y, float w, float h, float u0, float v0, float u1, float v1, float radius, int argb) {
        var textures = Minecraft.getInstance().getTextureManager();
        if (textures.get(id) == null) {
            flush();
            textures.bind(id);  // loads it
        }
        var loaded = textures.get(id);
        if (loaded != null) picture(loaded.getGlId(), x, y, w, h, u0, v0, u1, v1, radius, argb);
    }

    public void picture(int glTexture, float x, float y, float w, float h, float u0, float v0, float u1, float v1, float radius, int argb) {
        float x0 = Math.round(ox + x * scale), y0 = Math.round(oy + y * scale);
        float x1 = Math.round(ox + (x + w) * scale), y1 = Math.round(oy + (y + h) * scale);
        float hw = (x1 - x0) / 2, hh = (y1 - y0) / 2, r = Math.min(radius * scale, Math.min(hw, hh));
        room(glTexture);
        int c = fade(argb);
        vertex(x0, y0, -hw, -hh, hw, hh, r, 0, u0, v0, PICTURE, c);
        vertex(x1, y0, hw, -hh, hw, hh, r, 0, u1, v0, PICTURE, c);
        vertex(x1, y1, hw, hh, hw, hh, r, 0, u1, v1, PICTURE, c);
        vertex(x0, y1, -hw, hh, hw, hh, r, 0, u0, v1, PICTURE, c);
    }

    /** A player's face from their skin, hat layer included. */
    public void face(Identifier skin, float x, float y, float size, float radius) {
        picture(skin, x, y, size, size, 8 / 64f, 8 / 64f, 16 / 64f, 16 / 64f, radius, 0xFFFFFFFF);
        picture(skin, x, y, size, size, 40 / 64f, 8 / 64f, 48 / 64f, 16 / 64f, radius, 0xFFFFFFFF);
    }

    /** An item as the inventory draws it, with its count and damage bar if asked for. */
    public void item(ItemStack stack, float x, float y, float size, boolean decorations) {
        if (stack == null) return;
        raw(() -> {
            GlStateManager.translatef(Math.round(ox + x * scale), Math.round(oy + y * scale), 0);
            float s = size * scale / 16f;
            GlStateManager.scalef(s, s, 1);
            Minecraft mc = Minecraft.getInstance();
            GlStateManager.enableDepthTest();
            GlStateManager.enableAlphaTest();
            GlStateManager.enableRescaleNormal();
            Lighting.turnOnGui();
            mc.getItemRenderer().renderGuiItem(stack, 0, 0);
            if (decorations) mc.getItemRenderer().renderGuiItemDecoration(mc.textRenderer, stack, 0, 0);
            Lighting.turnOff();
            GlStateManager.disableRescaleNormal();
        });
    }

    /** Runs Minecraft's own drawing code inside the canvas, with one unit to a pixel and the origin at the top left. */
    public void raw(Runnable drawing) {
        flush();
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.ortho(0, width, height, 0, 1000, 3000);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.translatef(0, 0, -2000);
        GlStateManager.enableTexture();
        GlStateManager.color4f(1, 1, 1, alpha);
        try {
            drawing.run();
        } finally {
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.popMatrix();
            texture = 0;
            state();
            scissor();
        }
    }

    // --- Text ---

    /** Text with its capitals centred on y. Understands Minecraft's section-sign colours. Returns the width. */
    public float text(String text, float x, float centreY, float size, Weight weight, int argb) {
        return draw(text, x, centreY, size, weight, argb, false);
    }

    public float text(String text, float x, float centreY, float size, int argb) {
        return draw(text, x, centreY, size, Weight.MEDIUM, argb, false);
    }

    /** With a one-unit shadow, for text that sits straight on the game. */
    public float shadowText(String text, float x, float centreY, float size, Weight weight, int argb) {
        float offset = Math.max(1 / scale, size / 13f);
        draw(text, x + offset, centreY + offset, size, weight, Theme.alpha(0xFF000000, (argb >>> 24) / 255f * 0.65f), true);
        return draw(text, x, centreY, size, weight, argb, false);
    }

    public void centred(String text, float centreX, float centreY, float size, Weight weight, int argb) {
        text(text, centreX - width(text, size, weight) / 2, centreY, size, weight, argb);
    }

    public void right(String text, float rightX, float centreY, float size, Weight weight, int argb) {
        text(text, rightX - width(text, size, weight), centreY, size, weight, argb);
    }

    public void icon(char icon, float centreX, float centreY, float size, int argb) {
        Face face = Fonts.face(Weight.MEDIUM, size * scale);
        Glyph glyph = face.glyph(icon);
        float px = Math.round(ox + centreX * scale - glyph.w() / 2f), py = Math.round(oy + centreY * scale - glyph.h() / 2f);
        quad(glyph, px, py, fade(argb));
    }

    public float width(String text, float size, Weight weight) {
        if (text == null || text.isEmpty()) return 0;
        text = RightToLeft.shown(Names.shown(text));
        Face face = Fonts.face(weight, size * scale);
        float width = 0;
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            if (c == '\u00a7' && i < text.length()) {
                i++;
                continue;
            }
            width += face.glyph(c).advance();
        }
        return width / scale;
    }

    public float width(String text, float size) {
        return width(text, size, Weight.MEDIUM);
    }

    /** The text, cut with an ellipsis if it's wider than this. */
    public String fit(String text, float maxWidth, float size, Weight weight) {
        if (width(text, size, weight) <= maxWidth) return text;
        int end = text.length();
        while (end > 0 && width(text.substring(0, end) + "\u2026", size, weight) > maxWidth) end--;
        return text.substring(0, end).stripTrailing() + "\u2026";
    }

    private float draw(String text, float x, float centreY, float size, Weight weight, int argb, boolean oneColour) {
        if (text == null || text.isEmpty() || alpha <= 0) return 0;
        text = RightToLeft.shown(Names.shown(text));
        Face face = Fonts.face(weight, size * scale);
        float start = ox + x * scale, pen = start;
        float baseline = Math.round(oy + centreY * scale + face.capHeight / 2);
        int colour = fade(argb);
        for (int i = 0; i < text.length(); ) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            if (c == '\u00a7' && i < text.length()) {
                int code = Character.digit(text.charAt(i++), 16);
                char letter = text.charAt(i - 1);
                if (!oneColour) {
                    if (code >= 0) colour = fade(Theme.alpha(Theme.mc(code), (argb >>> 24) / 255f));
                    else if (letter == 'r' || letter == 'R') colour = fade(argb);
                }
                continue;
            }
            Glyph glyph = face.glyph(c);
            if (glyph.w() > 0) {
                float top = c >= 0xE000 && c < 0xF900
                        ? Math.round(oy + centreY * scale - glyph.h() / 2f)  // icons sit on the text's middle
                        : baseline + glyph.top();
                quad(glyph, Math.round(pen) + glyph.left(), top, colour);
            }
            pen += glyph.advance();
        }
        return (pen - start) / scale;
    }

    private void quad(Glyph g, float x, float y, int colour) {
        room(Fonts.texture());
        float u0 = g.x() / (float) Fonts.ATLAS, v0 = g.y() / (float) Fonts.ATLAS;
        float u1 = (g.x() + g.w()) / (float) Fonts.ATLAS, v1 = (g.y() + g.h()) / (float) Fonts.ATLAS;
        vertex(x, y, 0, 0, 0, 0, 0, 0, u0, v0, GLYPH, colour);
        vertex(x + g.w(), y, 0, 0, 0, 0, 0, 0, u1, v0, GLYPH, colour);
        vertex(x + g.w(), y + g.h(), 0, 0, 0, 0, 0, 0, u1, v1, GLYPH, colour);
        vertex(x, y + g.h(), 0, 0, 0, 0, 0, 0, u0, v1, GLYPH, colour);
    }

    // --- Batch ---

    private int fade(int argb) {
        int a = Math.round((argb >>> 24) * alpha);
        // As the bytes r, g, b, a in memory on a little-endian machine.
        return a << 24 | (argb & 255) << 16 | argb & 0xFF00 | argb >> 16 & 255;
    }

    private void room(int wanted) {
        if (!drawing) throw new IllegalStateException("Drawing outside Canvas.begin and end");
        if (wanted != texture) {
            flush();
            texture = wanted;
        }
        if (vertices.remaining() < STRIDE * 4) {
            ByteBuffer larger = BufferUtils.createByteBuffer(vertices.capacity() * 2);
            vertices.flip();
            larger.put(vertices);
            vertices = larger;
        }
    }

    private void vertex(float x, float y, float lx, float ly, float hw, float hh, float r, float stroke, float u, float v, float mode, int colour) {
        vertices.putFloat(x).putFloat(y).putFloat(lx).putFloat(ly).putFloat(hw).putFloat(hh).putFloat(r).putFloat(stroke)
                .putFloat(u).putFloat(v).putFloat(mode).putInt(colour);
    }

    /** Glyphs are uploaded in the middle of a frame; that must not disturb what the batch thinks is bound. */
    void bindForUpload(int id) {
        GlStateManager.activeTexture(GL13.GL_TEXTURE0);
        GlStateManager.bindTexture(id);
    }

    public void flush() {
        if (vertices.position() == 0) return;
        int count = vertices.position() / STRIDE;
        vertices.flip();
        GlStateManager.bindTexture(texture);
        GL20.glUseProgram(program);
        GL20.glUniform2f(uScreen, width, height);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices, GL15.GL_STREAM_DRAW);
        attribute(0, 4, 0);   // position, local position
        attribute(1, 4, 16);  // half size, radius, stroke
        attribute(2, 3, 32);  // u, v, mode
        GL20.glEnableVertexAttribArray(3);
        GL20.glVertexAttribPointer(3, 4, GL11.GL_UNSIGNED_BYTE, true, STRIDE, 44L);
        GL11.glDrawArrays(GL11.GL_QUADS, 0, count);
        for (int i = 0; i < 4; i++) GL20.glDisableVertexAttribArray(i);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        GL20.glUseProgram(0);
        vertices.clear();
    }

    private static void attribute(int index, int size, long offset) {
        GL20.glEnableVertexAttribArray(index);
        GL20.glVertexAttribPointer(index, size, GL11.GL_FLOAT, false, STRIDE, offset);
    }

    private void create() {
        program = GL20.glCreateProgram();
        GL20.glAttachShader(program, compile(GL20.GL_VERTEX_SHADER, """
                #version 120
                attribute vec4 aPlace;
                attribute vec4 aBox;
                attribute vec3 aPicture;
                attribute vec4 aColour;
                uniform vec2 uScreen;
                varying vec2 vLocal;
                varying vec4 vBox;
                varying vec3 vPicture;
                varying vec4 vColour;
                void main() {
                    vLocal = aPlace.zw;
                    vBox = aBox;
                    vPicture = aPicture;
                    vColour = aColour;
                    gl_Position = vec4(aPlace.x / uScreen.x * 2.0 - 1.0, 1.0 - aPlace.y / uScreen.y * 2.0, 0.0, 1.0);
                }
                """));
        GL20.glAttachShader(program, compile(GL20.GL_FRAGMENT_SHADER, """
                #version 120
                uniform sampler2D uTexture;
                varying vec2 vLocal;
                varying vec4 vBox;
                varying vec3 vPicture;
                varying vec4 vColour;
                float box(vec2 p, vec2 b, float r) {
                    vec2 q = abs(p) - b + r;
                    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
                }
                void main() {
                    vec4 texel = texture2D(uTexture, vPicture.xy);
                    if (vPicture.z > 0.5 && vPicture.z < 1.5) {
                        gl_FragColor = vec4(vColour.rgb, vColour.a * texel.a);
                        return;
                    }
                    float d = box(vLocal, vBox.xy, vBox.z);
                    float cover = clamp(0.5 - d, 0.0, 1.0);
                    if (vBox.w > 0.0) cover *= clamp(d + vBox.w + 0.5, 0.0, 1.0);
                    gl_FragColor = (vPicture.z > 1.5 ? texel * vColour : vColour) * vec4(1.0, 1.0, 1.0, cover);
                }
                """));
        GL20.glBindAttribLocation(program, 0, "aPlace");
        GL20.glBindAttribLocation(program, 1, "aBox");
        GL20.glBindAttribLocation(program, 2, "aPicture");
        GL20.glBindAttribLocation(program, 3, "aColour");
        GL20.glLinkProgram(program);
        if (GL20.glGetProgrami(program, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            throw new IllegalStateException("Interface shader: " + GL20.glGetProgramInfoLog(program, 4096));
        }
        uScreen = GL20.glGetUniformLocation(program, "uScreen");
        vbo = GL15.glGenBuffers();
    }

    private static int compile(int type, String source) {
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            throw new IllegalStateException("Interface shader: " + GL20.glGetShaderInfoLog(shader, 4096));
        }
        return shader;
    }
}
