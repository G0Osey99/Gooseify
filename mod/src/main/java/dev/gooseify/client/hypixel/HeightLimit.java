package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.hud.Spots;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.core.parse.ChatLines;
import net.minecraft.block.Block;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;

/** How far the player can still build up in Bed Wars and The Bridge, and which blocks are as high as they go. */
public final class HeightLimit extends TextHud {
    /** How long Hypixel may take to say no to a block. */
    private static final long ANSWER_MS = 1500;

    private static final int NEAR = 15;
    /** Minecraft's own, in every world. */
    private static final int TOP = 256;

    private final Toggle shade = toggle("shade", "Darken blocks at the limit", true).about("The highest ones you or anyone else can place");
    private final Colour shadeColour = colour("shade-colour", "Colour over them", 0xB3000000).when(shade::on);
    private final Toggle number = toggle("number", "Blocks left", true).about("A number at the top of the screen");
    private final Toggle near = toggle("near", "Only near the limit", true).about("From " + NEAR + " blocks away").when(number::on);
    private final Slider warn = slider("warn", "Turns amber at", 5, 0, 20, 1).unit(" left").when(number::on);
    private final Toggle everywhere = toggle("everywhere", "Minecraft's own limit too", true).about("Height 255, in any world");

    private final TopBlocks blocks = new TopBlocks();

    private int left;
    /** The highest block the player just put down, until the server has had time to refuse it. */
    private BlockPos spot;
    private Block block;
    private long placed;

    HeightLimit() {
        super("height-limit", "Height limit", "Shows how high you can build", Icons.RULER, Category.HYPIXEL, true, Spots.heightLimit());
        keywords("bed wars bridge build max height y blocks darken overlay");
        boxShownBy(number);
        styled();
    }

    /** The player is putting a block here. */
    public void placing(ClientWorld world, BlockPos pos, Block put) {
        if (!world.getBlockState(pos).getBlock().canBeReplaced(world, pos)) return;
        long now = System.currentTimeMillis();
        // Bridging on while the answer is on its way: the one refused is the highest.
        if (spot == null || now - placed > ANSWER_MS || pos.getY() >= spot.getY()) {
            spot = pos;
            block = put;
            placed = now;
        }
    }

    /** A line from the server, from chat or from above the hotbar. */
    public void heard(String plain) {
        if (spot == null || !ChatLines.tooHigh(plain) || !StatsEngine.running()) return;
        if (System.currentTimeMillis() - placed < ANSWER_MS) StatsEngine.core().buildRefused(spot.getY());
        spot = null;
    }

    @Override
    public boolean chat(String formatted, String plain) {
        heard(plain);
        return false;
    }

    /** The game's, or Minecraft's own, or 0 if it's to be left out. */
    private int limit() {
        int known = StatsEngine.running() ? StatsEngine.snapshot().buildLimit() : 0;
        return known != 0 ? known : everywhere.on() ? TOP : 0;
    }

    @Override
    public void tick() {
        if (spot != null && System.currentTimeMillis() - placed > ANSWER_MS) {
            if (StatsEngine.running() && mc.world.getBlockState(spot).getBlock() == block) StatsEngine.core().built(spot.getY());
            spot = null;
        }
        int limit = shade.on() ? limit() : 0;
        if (limit == 0) blocks.clear();
        else blocks.find(limit, limit == TOP ? null : TopBlocks.PLACED);
    }

    @Override
    public void worldChanged() {
        spot = null;
    }

    @Override
    protected void onDisable() {
        spot = null;
        blocks.clear();
    }

    public void renderBlocks(float tickDelta) {
        if (active() && shade.on()) blocks.render(tickDelta, shadeColour.argb());
    }

    @Override
    protected String value(boolean sample) {
        if (!number.on()) return null;
        if (sample) left = 12;
        else {
            int limit = limit();
            if (limit == 0) return null;
            left = Math.max(0, limit - (int) Math.floor(mc.player.y + 0.01));
            if (left > NEAR && (near.on() || limit == TOP)) return null;
        }
        return Integer.toString(left);
    }

    @Override
    protected String label() {
        return "to limit";
    }

    @Override
    protected int valueColour() {
        return left == 0 ? Theme.BAD : left <= warn.asInt() ? Theme.CAUTION : super.valueColour();
    }
}
