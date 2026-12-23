package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Slider;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.entity.PrimedTntEntity;
import org.lwjgl.opengl.GL11;

import java.util.Locale;

/** Seconds over lit TNT. Unlike a name, it can't be seen through walls. */
public final class TntTimer extends Module {
    private static final float SCALE = 0.0267f, FURTHEST = 32;
    /** The game starts counting at this when a server says there's TNT. A server never says how long it burns. */
    private static final int USUAL = 80;

    private final Slider fuse = slider("fuse", "Fuse", 4, 1, 8, 0.1).unit(" s").about("Servers don't say how long theirs is. It's 4 seconds in Minecraft");
    private final Colour colour = colour("colour", "Colour", 0xFFFFFFFF);
    private final Colour last = colour("last-colour", "In the last second", 0xFFFF5555);

    public TntTimer() {
        super("tnt-timer", "TNT timer", "Seconds left over lit TNT", Icons.TIMER, Category.PVP, true);
        keywords("countdown fuse explosion bomb primed explode");
    }

    /** What to write, or null when a server's TNT is burning longer than expected. */
    static String text(int ticks, float tickDelta, double fuse) {
        double left = (ticks - tickDelta - USUAL) / 20 + fuse;
        return left < 0.05 ? null : String.format(Locale.ROOT, "%.1f", left);
    }

    public void draw(PrimedTntEntity tnt, EntityRenderDispatcher dispatcher, double x, double y, double z, float tickDelta) {
        if (!active() || x * x + y * y + z * z > FURTHEST * FURTHEST) return;
        String text = text(tnt.fuseTimer, tickDelta, fuse.get());
        if (text == null) return;
        TextRenderer writer = mc.textRenderer;
        GlStateManager.pushMatrix();
        GlStateManager.translatef((float) x, (float) y + tnt.height + 0.45f, (float) z);
        GlStateManager.rotatef(-dispatcher.cameraYaw, 0, 1, 0);
        GlStateManager.rotatef(dispatcher.cameraPitch, 1, 0, 0);
        GlStateManager.scalef(-SCALE, -SCALE, SCALE);
        GlStateManager.disableLighting();
        GlStateManager.depthMask(false);  // or the shadow fights with the text
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        boolean soon = text.charAt(0) == '0' || text.equals("1.0");
        writer.drawWithShadow(text, -writer.getWidth(text) / 2f, 0, (soon ? last : colour).argb());
        GlStateManager.disableBlend();
        GlStateManager.depthMask(true);
        GlStateManager.enableLighting();
        GlStateManager.color4f(1, 1, 1, 1);
        GlStateManager.popMatrix();
    }
}
