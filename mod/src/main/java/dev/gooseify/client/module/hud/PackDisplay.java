package dev.gooseify.client.module.hud;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.mixin.hud.UnopenedPackAccessor;
import dev.gooseify.client.module.Category;
import net.minecraft.client.render.texture.TextureUtil;
import net.minecraft.client.render.texture.DynamicTexture;
import net.minecraft.client.resource.pack.ResourcePacks;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;

/** The resource pack on top of the player's list. */
public final class PackDisplay extends HudModule {
    private static final float ICON = 20, PAD = 6, GAP = 6, LONGEST = 180;

    private Object pack;
    private String name = "", fitted = "";
    private BufferedImage picture;
    private int texture = -1, texturePixels;
    private float fittedFor;

    public PackDisplay() {
        super("pack", "Resource pack", "The pack you're using", Icons.IMAGE, Category.HUD, false, Spots.pack());
        keywords("texture pack display icon");
        styled();
    }

    @Override
    public void tick() {
        ResourcePacks packs = mc.getResourcePacks();
        List<ResourcePacks.UnopenedPack> selected = packs.getSelectedPacks();
        Object top = selected.isEmpty() ? packs.defaultPack : selected.getLast();
        if (top == pack) return;
        pack = top;
        fittedFor = 0;
        texturePixels = 0;
        if (top instanceof ResourcePacks.UnopenedPack chosen) {
            name = chosen.getName().replaceFirst("(?i)\\.zip$", "").strip();
            picture = ((UnopenedPackAccessor) chosen).gooseify$icon();
        } else {
            name = "Default";
            try {
                picture = packs.defaultPack.getIcon();
            } catch (IOException | RuntimeException e) {
                Gooseify.LOG.warn("The default resource pack has no picture", e);
                picture = null;
            }
        }
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        if (name.isEmpty()) return false;
        // The limit is on what's measured, which changes a little with the text's real pixel size.
        if (fittedFor != c.scale()) {
            fittedFor = c.scale();
            fitted = c.fit(name, LONGEST, TextHud.SIZE, style().weight());
        }
        width = PAD + ICON + GAP + c.width(fitted, TextHud.SIZE, style().weight()) + PAD + 2;
        height = 28;
        return true;
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        HudStyle style = style();
        style.panel(c, 0, 0, width, height);
        float y = (height - ICON) / 2;
        if (picture == null) c.icon(Icons.IMAGE, PAD + ICON / 2, height / 2, 16, style.label.argb());
        else c.picture(texture(Math.max(1, Math.round(ICON * c.scale()))), PAD, y, ICON, ICON, 0, 0, 1, 1, 3, 0xFFFFFFFF);
        style.write(c, fitted, PAD + ICON + GAP, height / 2, TextHud.SIZE, style.text.argb());
    }

    /** The picture at exactly the size it's drawn: packs come with anything from 32 to 1024 pixels. */
    private int texture(int pixels) {
        if (pixels == texturePixels) return texture;
        texturePixels = pixels;
        BufferedImage small = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_ARGB);
        var g = small.createGraphics();
        g.drawImage(picture.getScaledInstance(pixels, pixels, Image.SCALE_AREA_AVERAGING), 0, 0, null);
        g.dispose();
        if (texture != -1) TextureUtil.deleteTextures(texture);
        texture = new DynamicTexture(small).getGlId();
        return texture;
    }
}
