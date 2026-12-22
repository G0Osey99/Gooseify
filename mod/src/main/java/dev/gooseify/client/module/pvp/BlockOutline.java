package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.HitResult;
import org.lwjgl.opengl.GL11;

/** The outline around the block you're looking at. */
public final class BlockOutline extends Module {
    private static final double GROW = 0.002;

    private final Colour colour = colour("colour", "Outline colour", 0xB3FFFFFF);
    private final Slider lineWidth = slider("width", "Width", 2, 1, 10, 0.5).unit(" px");
    private final Toggle fill = toggle("fill", "Fill", false);
    private final Colour fillColour = colour("fill-colour", "Fill colour", 0x33FFFFFF).when(fill::on);
    private final Toggle whole = toggle("whole", "Always a full block", false).about("Also around stairs, fences and other shapes");

    public BlockOutline() {
        super("block-outline", "Block outline", "Around the block you look at", Icons.SQUARE_DASHED, Category.VISUAL, false);
        keywords("overlay selection highlight");
    }

    /** In place of Minecraft's, whenever Minecraft would draw one. */
    public void render(Entity camera, HitResult hit, float tickDelta) {
        BlockPos pos = hit.getPos();
        Block block = mc.world.getBlockState(pos).getBlock();
        if (block.getMaterial() == Material.AIR || !mc.world.getWorldBorder().contains(pos)) return;
        block.updateShape(mc.world, pos);
        Box shape = whole.on() ? new Box(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1)
                : block.getOutlineShape(mc.world, pos);
        shape = shape.grown(GROW, GROW, GROW).moved(-lerp(camera.prevX, camera.x, tickDelta), -lerp(camera.prevY, camera.y, tickDelta),
                -lerp(camera.prevZ, camera.z, tickDelta));

        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.disableTexture();
        GlStateManager.depthMask(false);
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuffer();
        if (fill.on()) {
            buffer.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_COLOR);
            Boxes.faces(buffer, shape, fillColour.argb());
            tesselator.end();
        }
        GL11.glLineWidth(lineWidth.asFloat());
        buffer.begin(GL11.GL_LINES, DefaultVertexFormat.POSITION_COLOR);
        Boxes.edges(buffer, shape, colour.argb());
        tesselator.end();
        GL11.glLineWidth(1);
        GlStateManager.depthMask(true);
        GlStateManager.enableTexture();
        GlStateManager.disableBlend();
        GlStateManager.color4f(1, 1, 1, 1);
    }

    private static double lerp(double from, double to, float t) {
        return from + (to - from) * t;
    }
}
