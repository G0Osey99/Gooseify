package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.vertex.BufferBuilder;
import net.minecraft.client.render.vertex.DefaultVertexFormat;
import net.minecraft.client.render.vertex.Tesselator;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.living.ArmorStandEntity;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.FishingBobberEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.entity.projectile.ThrownEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * What F3+B shows, with choices. Boxes are noted while Minecraft draws each entity and drawn together afterwards, so
 * terrain and entities in front still cover them. Invisible entities get none, as with F3+B.
 */
public final class Hitboxes extends Module {
    private final Toggle players = toggle("players", "Players", true).group("Show on");
    private final Toggle mobs = toggle("mobs", "Mobs and animals", true).group("Show on");
    private final Toggle projectiles = toggle("projectiles", "Arrows and thrown things", true).group("Show on");
    private final Toggle items = toggle("items", "Dropped items", false).group("Show on");
    private final Toggle others = toggle("others", "Everything else", false).group("Show on").about("Boats, minecarts, armour stands and so on");
    private final Colour colour = colour("colour", "Box colour", 0xFFFFFFFF).group("Lines");
    private final Slider lineWidth = slider("width", "Line width", 2, 1, 6, 0.5).unit(" px").group("Lines");
    private final Toggle eyes = toggle("eyes", "Eye line", true).group("Lines");
    private final Colour eyeColour = colour("eye-colour", "Eye line colour", 0xFFFF0000).group("Lines").when(eyes::on);
    private final Toggle look = toggle("look", "Look direction", true).group("Lines");
    private final Colour lookColour = colour("look-colour", "Look direction colour", 0xFF0000FF).group("Lines").when(look::on);

    private record Seen(Entity entity, double x, double y, double z) {
    }

    private final List<Seen> seen = new ArrayList<>();
    private float tickDelta;

    public Hitboxes() {
        super("hitboxes", "Hitboxes", "F3+B's boxes in your colours", Icons.BOX, Category.PVP, false);
        keywords("f3 b outline entity");
    }

    /** Called where Minecraft would draw this entity's box. */
    public void note(Entity entity, double x, double y, double z, float tickDelta) {
        if (!wanted(entity)) return;
        seen.add(new Seen(entity, x, y, z));
        this.tickDelta = tickDelta;
    }

    private boolean wanted(Entity entity) {
        if (entity instanceof PlayerEntity) return players.on();
        if (entity instanceof LivingEntity && !(entity instanceof ArmorStandEntity)) return mobs.on();
        if (entity instanceof ItemEntity) return items.on();
        if (entity instanceof ArrowEntity || entity instanceof ThrownEntity || entity instanceof ProjectileEntity || entity instanceof FishingBobberEntity) {
            return projectiles.on();
        }
        return others.on();
    }

    /** Before Minecraft draws the world's entities. Ones drawn in the inventory are noted too, and aren't wanted. */
    public void begin() {
        seen.clear();
    }

    /** After every entity. */
    public void render() {
        if (seen.isEmpty()) return;
        GlStateManager.disableTexture();
        GlStateManager.disableLighting();
        GlStateManager.disableFog();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.depthMask(false);
        GL11.glLineWidth(lineWidth.asFloat());
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuffer();
        buffer.begin(GL11.GL_LINES, DefaultVertexFormat.POSITION_COLOR);
        for (Seen s : seen) add(buffer, s);
        tesselator.end();
        seen.clear();
        GL11.glLineWidth(1);
        GlStateManager.depthMask(true);
        GlStateManager.disableBlend();
        GlStateManager.enableFog();
        GlStateManager.enableTexture();
        GlStateManager.color4f(1, 1, 1, 1);
    }

    private void add(BufferBuilder buffer, Seen s) {
        Entity e = s.entity;
        Boxes.edges(buffer, e.getShape().moved(s.x - e.x, s.y - e.y, s.z - e.z), colour.argb());
        if (!(e instanceof LivingEntity)) return;
        double eye = s.y + e.getEyeHeight(), r = e.width / 2;
        if (eyes.on()) Boxes.edges(buffer, new Box(s.x - r, eye - 0.01, s.z - r, s.x + r, eye + 0.01, s.z + r), eyeColour.argb());
        if (look.on()) {
            Vec3d to = e.getRotationVector(tickDelta);
            Boxes.line(buffer, s.x, eye, s.z, s.x + to.x * 2, eye + to.y * 2, s.z + to.z * 2, lookColour.argb());
        }
    }
}
