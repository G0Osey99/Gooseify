package dev.gooseify.client.module.hud;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Thumbnail;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.mixin.hud.UnopenedPackAccessor;
import dev.gooseify.client.module.Category;
import net.minecraft.client.resource.pack.ResourcePacks;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.List;

/** The resource pack on top of the player's list. */
public final class PackDisplay extends HudModule {
    private static final float ICON = 20, PAD = 6, GAP = 6, LONGEST = 180;

    private Object pack;
    private String name = "", fitted = "";
    private Thumbnail picture;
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
        if (picture != null) picture.close();
        picture = null;
        if (top instanceof ResourcePacks.UnopenedPack chosen) {
            name = chosen.getName().replaceFirst("(?i)\\.zip$", "").strip();
            BufferedImage icon = ((UnopenedPackAccessor) chosen).gooseify$icon();
            if (icon != null) picture = new Thumbnail(icon);
        } else {
            name = "Default";
            try {
                picture = new Thumbnail(packs.defaultPack.getIcon());
            } catch (IOException | RuntimeException e) {
                Gooseify.LOG.warn("The default resource pack has no picture", e);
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
        else picture.draw(c, PAD, y, ICON, 3);
        style.write(c, fitted, PAD + ICON + GAP, height / 2, TextHud.SIZE, style.text.argb());
    }
}
