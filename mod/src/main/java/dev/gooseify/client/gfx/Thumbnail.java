package dev.gooseify.client.gfx;

import net.minecraft.client.render.texture.TextureUtil;
import net.minecraft.client.render.texture.DynamicTexture;

import java.awt.Image;
import java.awt.image.BufferedImage;

/** A picture at exactly the size it's drawn: packs come with anything from 32 to 1024 pixels. */
public final class Thumbnail {
    private final BufferedImage picture;
    private int texture = -1, pixels;

    public Thumbnail(BufferedImage picture) {
        this.picture = picture;
    }

    public void draw(Canvas c, float x, float y, float size, float radius) {
        c.picture(texture(Math.max(1, Math.round(size * c.scale()))), x, y, size, size, 0, 0, 1, 1, radius, 0xFFFFFFFF);
    }

    private int texture(int wanted) {
        if (wanted == pixels) return texture;
        close();
        BufferedImage small = new BufferedImage(wanted, wanted, BufferedImage.TYPE_INT_ARGB);
        var g = small.createGraphics();
        g.drawImage(picture.getScaledInstance(wanted, wanted, Image.SCALE_AREA_AVERAGING), 0, 0, null);
        g.dispose();
        texture = new DynamicTexture(small).getGlId();
        pixels = wanted;
        return texture;
    }

    /** Lets go of the texture. It can still be drawn, which makes it again. */
    public void close() {
        if (texture != -1) TextureUtil.deleteTextures(texture);
        texture = -1;
        pixels = 0;
    }
}
