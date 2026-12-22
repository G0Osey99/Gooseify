package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Slider;
import net.minecraft.client.render.platform.GLX;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

/**
 * Shows each frame mixed with a picture of the ones before it. That picture has more than 8 bits a colour and takes in a
 * new frame only so often: at high frame rates one frame changes it so little that rounding would lose the change and
 * leave ghosts behind.
 */
public final class MotionBlur extends Module {
    private static final double STORE_EVERY = 1 / 120.0;

    private final Slider strength = slider("strength", "Strength", 50, 5, 100, 5).unit("%");

    private int frame, trail, framebuffer;
    private int width, height;
    private boolean fresh = true;
    private long stored;

    public MotionBlur() {
        super("motion-blur", "Motion blur", "Movement leaves a short trail", Icons.WIND, Category.VISUAL, false);
        keywords("smooth trail cinematic");
    }

    @Override
    protected void onDisable() {
        free();
    }

    @Override
    public void worldChanged() {
        fresh = true;
    }

    /** After the world and hand, before anything on top of them. */
    public void render() {
        if (!active() || !GLX.useFramebufferObjects) return;
        if (width != mc.width || height != mc.height) {
            free();
            create();
        }
        long now = System.nanoTime();
        double since = (now - stored) / 1e9;
        float keep = fresh ? 0 : BlurMath.keep(since, strength.get() / 100);
        boolean store = fresh || since >= STORE_EVERY;

        begin();
        GlStateManager.enableBlend();
        if (store) {
            // Whatever Argentum or Minecraft is drawing into: that isn't always Minecraft's own framebuffer.
            int target = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
            GlStateManager.bindTexture(frame);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
            GLX.bindFramebuffer(GLX.GL_FRAMEBUFFER, framebuffer);
            // The picture itself stays opaque.
            GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
            fill(1 - keep);
            GLX.bindFramebuffer(GLX.GL_FRAMEBUFFER, target);
            stored = now;
            fresh = false;
        }
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.colorMask(true, true, true, false);
        GlStateManager.bindTexture(trail);
        fill(store ? 1 : keep);
        GlStateManager.disableBlend();
        end();
    }

    private static void begin() {
        GlStateManager.activeTexture(GL13.GL_TEXTURE0);
        GlStateManager.enableTexture();
        GlStateManager.disableLighting();
        GlStateManager.disableFog();
        GlStateManager.disableAlphaTest();
        GlStateManager.disableDepthTest();
        GlStateManager.depthMask(false);
        GlStateManager.disableCull();
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        GlStateManager.loadIdentity();
    }

    private static void end() {
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.popMatrix();
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.popMatrix();
        GlStateManager.bindTexture(0);
        GlStateManager.colorMask(true, true, true, true);
        GlStateManager.color4f(1, 1, 1, 1);
        GlStateManager.enableCull();
        GlStateManager.depthMask(true);
        GlStateManager.enableDepthTest();
        GlStateManager.enableAlphaTest();
    }

    private static void fill(float alpha) {
        GlStateManager.color4f(1, 1, 1, alpha);
        BufferBuilder buffer = Tesselator.getInstance().getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX);
        buffer.vertex(-1, -1, 0).texture(0, 0).nextVertex();
        buffer.vertex(1, -1, 0).texture(1, 0).nextVertex();
        buffer.vertex(1, 1, 0).texture(1, 1).nextVertex();
        buffer.vertex(-1, 1, 0).texture(0, 1).nextVertex();
        Tesselator.getInstance().end();
    }

    private void create() {
        width = mc.width;
        height = mc.height;
        // No alpha: what the game leaves in its framebuffer's alpha would change how much of each pixel is mixed in.
        frame = texture(GL11.GL_RGB8);
        int target = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        framebuffer = GLX.genFramebuffers();
        GLX.bindFramebuffer(GLX.GL_FRAMEBUFFER, framebuffer);
        if (!attach(GL30.GL_RGBA16F)) {
            GlStateManager.deleteTextures(trail);
            attach(GL11.GL_RGBA8);
        }
        GLX.bindFramebuffer(GLX.GL_FRAMEBUFFER, target);
        fresh = true;
    }

    private boolean attach(int format) {
        trail = texture(format);
        GLX.framebufferTexture2D(GLX.GL_FRAMEBUFFER, GLX.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, trail, 0);
        return GLX.checkFramebufferStatus(GLX.GL_FRAMEBUFFER) == GLX.GL_FRAMEBUFFER_COMPLETE;
    }

    private int texture(int format) {
        int id = GlStateManager.genTextures();
        GlStateManager.bindTexture(id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, format, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        return id;
    }

    private void free() {
        if (framebuffer != 0) GLX.deleteFramebuffers(framebuffer);
        if (frame != 0) GlStateManager.deleteTextures(frame);
        if (trail != 0) GlStateManager.deleteTextures(trail);
        framebuffer = frame = trail = width = height = 0;
    }
}
