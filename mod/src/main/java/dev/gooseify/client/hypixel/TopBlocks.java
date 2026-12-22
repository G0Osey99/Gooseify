package dev.gooseify.client.hypixel;

import dev.gooseify.client.module.pvp.Boxes;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.chunk.WorldChunkSection;
import org.lwjgl.opengl.GL11;

import java.util.Arrays;
import java.util.Set;

/** The blocks in the highest layer you can build in, tinted. Drawn over the world, so it doesn't matter what draws the chunks. */
final class TopBlocks {
    /** What players can place in Bed Wars and The Bridge, so a map's own roofs mostly stay as they are. */
    static final Set<Block> PLACED = Set.of(Blocks.WOOL, Blocks.STAINED_HARDENED_CLAY, Blocks.HARDENED_CLAY, Blocks.STAINED_GLASS, Blocks.GLASS,
            Blocks.END_STONE, Blocks.PLANKS, Blocks.OBSIDIAN);

    private static final int CHUNKS = 4;
    /** Further below than this, nobody is looking at them. */
    private static final int NEAR = 64;
    private static final Direction[] SIDES = Direction.values();

    private final Minecraft mc = Minecraft.getInstance();
    private int[] xs = new int[64], zs = new int[64], sides = new int[64];
    private int count, y;

    void clear() {
        count = 0;
    }

    /** Looks for them again. limit: the first height that can't be built at. kinds: null for every solid block. */
    void find(int limit, Set<Block> kinds) {
        count = 0;
        y = limit - 1;
        ClientWorld world = mc.world;
        if (y < 0 || y > 255 || Math.abs(mc.player.y - y) > NEAR) return;
        int cx = (int) Math.floor(mc.player.x) >> 4, cz = (int) Math.floor(mc.player.z) >> 4;
        for (int x = cx - CHUNKS; x <= cx + CHUNKS; x++) {
            for (int z = cz - CHUNKS; z <= cz + CHUNKS; z++) {
                WorldChunkSection section = world.getChunkAt(x, z).getSections()[y >> 4];
                if (section != null && !section.isEmpty()) find(world, section, x << 4, z << 4, kinds);
            }
        }
    }

    private void find(ClientWorld world, WorldChunkSection section, int left, int top, Set<Block> kinds) {
        char[] states = section.getBlockStates();
        int layer = (y & 15) << 8;
        for (int i = 0; i < 256; i++) {
            if (states[layer | i] == 0) continue;
            if (!counts(section.getBlock(i & 15, y & 15, i >> 4), kinds)) continue;
            int x = left + (i & 15), z = top + (i >> 4), open = 0;
            BlockPos pos = new BlockPos(x, y, z);
            for (Direction side : SIDES) {
                Block beside = world.getBlockState(pos.offset(side)).getBlock();
                boolean covered = beside.isSolidRender() || side.getAxis() != Direction.Axis.Y && counts(beside, kinds);
                if (!covered) open |= 1 << side.ordinal();
            }
            if (open != 0) add(x, z, open);
        }
    }

    private static boolean counts(Block block, Set<Block> kinds) {
        return kinds == null ? block.isSolidRender() : kinds.contains(block);
    }

    private void add(int x, int z, int open) {
        if (count == xs.length) {
            xs = Arrays.copyOf(xs, count * 2);
            zs = Arrays.copyOf(zs, count * 2);
            sides = Arrays.copyOf(sides, count * 2);
        }
        xs[count] = x;
        zs[count] = z;
        sides[count++] = open;
    }

    void render(float tickDelta, int argb) {
        if (count == 0) return;
        Entity camera = mc.getCamera();
        double cx = camera.prevX + (camera.x - camera.prevX) * tickDelta, cy = camera.prevY + (camera.y - camera.prevY) * tickDelta;
        double cz = camera.prevZ + (camera.z - camera.prevZ) * tickDelta;
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.disableTexture();
        GlStateManager.disableAlphaTest();
        GlStateManager.depthMask(false);
        // Just in front of the block's own faces, as the cracks of one being broken are.
        GlStateManager.polygonOffset(-1, -1);
        GlStateManager.enablePolygonOffset();
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (int i = 0; i < count; i++) {
            for (Direction side : SIDES) if ((sides[i] & 1 << side.ordinal()) != 0) Boxes.face(buffer, side, xs[i] - cx, y - cy, zs[i] - cz, argb);
        }
        tesselator.end();
        GlStateManager.polygonOffset(0, 0);
        GlStateManager.disablePolygonOffset();
        GlStateManager.depthMask(true);
        GlStateManager.enableAlphaTest();
        GlStateManager.enableTexture();
        GlStateManager.disableBlend();
        GlStateManager.color4f(1, 1, 1, 1);
    }
}
