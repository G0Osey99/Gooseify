package dev.gooseify.client.gfx;

import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/** Our own pictures, kept with smaller copies so they stay smooth at any size. Render thread only. */
public final class Art {
    private static final Map<String, Integer> LOADED = new HashMap<>();

    private Art() {
    }

    /** A picture from the mod's textures folder. */
    public static int picture(String name) {
        return LOADED.computeIfAbsent(name, key -> {
            try (InputStream in = Art.class.getResourceAsStream("/assets/gooseify/textures/" + name)) {
                return upload(ImageIO.read(in));
            } catch (Exception e) {
                throw new IllegalStateException("Can't load the picture " + name, e);
            }
        });
    }

    private static int upload(BufferedImage image) {
        int w = image.getWidth(), h = image.getHeight();
        int[] argb = image.getRGB(0, 0, w, h, null, 0, w);
        ByteBuffer pixels = BufferUtils.createByteBuffer(w * h * 4);
        for (int p : argb) pixels.put((byte) (p >> 16)).put((byte) (p >> 8)).put((byte) p).put((byte) (p >>> 24));
        pixels.flip();
        int id = GL11.glGenTextures();
        Canvas.get().bindForUpload(id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR_MIPMAP_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_CLAMP);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_CLAMP);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL14.GL_GENERATE_MIPMAP, GL11.GL_TRUE);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
        return id;
    }
}
