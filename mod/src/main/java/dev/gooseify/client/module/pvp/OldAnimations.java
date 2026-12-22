package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Toggle;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.resource.model.ModelTransformation;
import net.minecraft.client.resource.model.ModelTransformations;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.UseAction;
import net.minecraft.world.HitResult;

/** How 1.7 moved. Only what's drawn changes; the server is told nothing different. */
public final class OldAnimations extends Module {
    private final Toggle blockHit = toggle("block-hit", "Block hitting", true).group("Swinging").about("Your sword swings while it blocks");
    private final Toggle eating = toggle("eating", "Eating and drinking", true).group("Swinging").about("Food and potions swing while you use them");
    private final Toggle bow = toggle("bow", "Drawing a bow", true).group("Swinging").about("Bows swing while you draw them");
    private final Toggle punching = toggle("punching", "Swing at blocks", true).group("Swinging")
            .about("Holding attack on a block swings while you use an item. Nothing is hit");
    private final Toggle positions = toggle("positions", "Items in your hand", true).group("Item positions").about("Swords, rods and bows sit where they used to");
    private final Toggle thirdPerson = toggle("third-person", "Items on players", true).group("Item positions").about("Including how a sword blocks");
    private final Toggle sneaking = toggle("sneaking", "Smooth sneaking", true).group("Body").about("The camera glides back up when you stop sneaking");
    private final Toggle redArmour = toggle("red-armour", "Red armour", true).group("Body").about("Armour turns red with the player who's hit");
    private final Toggle hearts = toggle("hearts", "Short heart flash", true).group("Body").about("Hearts flash for half as long when you're hit");

    private final SneakGlide glide = new SneakGlide();
    private LivingEntity holder;

    public OldAnimations() {
        super("old-animations", "Old animations", "Swings and blocks like 1.7", Icons.HISTORY, Category.PVP, true);
        keywords("1.7 blockhit block hit sword rod bow eat drink sneak armor health");
    }

    // --- Swinging ---

    /** How far the swing is while using an item, where 1.8 always has none. */
    public float swingWhile(UseAction action, float tickDelta) {
        if (!active()) return 0;
        boolean swings = switch (action) {
            case BLOCK -> blockHit.on();
            case EAT, DRINK -> eating.on();
            case BOW -> bow.on();
            default -> false;
        };
        return swings ? mc.player.getAttackAnimationProgress(tickDelta) : 0;
    }

    @Override
    public void tick() {
        glide.tick(mc.player.isSneaking());
        if (punching.on() && mc.screen == null && mc.player.hasItemInUse() && mc.options.attackKey.isPressed()
                && mc.crosshairTarget != null && mc.crosshairTarget.type == HitResult.Type.BLOCK) swingUnsent();
    }

    /** Swings the arm on this screen only. The player's own swingArm would also tell the server. */
    private static void swingUnsent() {
        if (mc.player.armSwinging && mc.player.armSwingingTicks >= 0 && mc.player.armSwingingTicks < 3) return;
        mc.player.armSwinging = true;
        mc.player.armSwingingTicks = -1;
    }

    // --- Item positions ---

    /** Who the next item is drawn for. */
    public void holder(LivingEntity entity) {
        holder = entity;
    }

    /**
     * Moves a flat item from 1.8's place in the hand to 1.7's, instead of the item model's own transform. Models a
     * resource pack has moved are left where the pack wants them. Returns false to use the model's transform.
     */
    public boolean place(ItemStack stack, boolean solid, ModelTransformations model, ModelTransformations.Type type) {
        if (solid || !active()) return false;
        Item item = stack.getItem();
        if (type == ModelTransformations.Type.FIRST_PERSON) {
            if (!positions.on() || !isVanillaFirstPerson(model.firstPerson)) return false;
            GlStateManager.scalef(0.5f, 0.5f, 0.5f);
            if (item.isFlippedWhenWielded()) GlStateManager.rotatef(180, 0, 1, 0);
            sprite();
            return true;
        }
        if (type != ModelTransformations.Type.THIRD_PERSON || !thirdPerson.on() || !item.isWielded() || !isVanillaThirdPerson(model.thirdPerson)) return false;
        GlStateManager.scalef(0.5f, 0.5f, 0.5f);
        if (item.isFlippedWhenWielded()) {
            GlStateManager.rotatef(180, 0, 0, 1);
            GlStateManager.translatef(0, -0.125f, 0);
        }
        if (isBlocking(holder)) {
            GlStateManager.translatef(0.05f, 0, -0.1f);
            GlStateManager.rotatef(-50, 0, 1, 0);
            GlStateManager.rotatef(-10, 1, 0, 0);
            GlStateManager.rotatef(-60, 0, 0, 1);
        }
        GlStateManager.translatef(0, 0.1875f, 0);
        GlStateManager.scalef(0.625f, -0.625f, 0.625f);
        GlStateManager.rotatef(-100, 1, 0, 0);
        GlStateManager.rotatef(45, 0, 1, 0);
        sprite();
        // The flip above mirrors the item. It's the same from both sides, so this turns the mirroring back unseen.
        GlStateManager.scalef(1, 1, -1);
        return true;
    }

    /** Where 1.7 put an item's picture in the hand, for a model centred on the origin at half size. */
    private static void sprite() {
        GlStateManager.translatef(0, -0.3f, 0);
        GlStateManager.scalef(1.5f, 1.5f, 1.5f);
        GlStateManager.rotatef(50, 0, 1, 0);
        GlStateManager.rotatef(335, 0, 0, 1);
        GlStateManager.translatef(0.0625f, -0.0625f, 0.46875f);
        GlStateManager.rotatef(180, 0, 1, 0);
        GlStateManager.translatef(0.5f, 0.5f, 0.5f);
        GlStateManager.scalef(2, 2, 2);
    }

    private static boolean isVanillaFirstPerson(ModelTransformation t) {
        return t.scale.x == 1.7f && t.scale.y == 1.7f && t.scale.z == 1.7f && t.rotation.x == 0 && t.rotation.z == 25
                && (t.rotation.y == -135 || t.rotation.y == 45) && t.translation.x == 0 && t.translation.y == 0.25f && t.translation.z == 0.125f;
    }

    private static boolean isVanillaThirdPerson(ModelTransformation t) {
        return t.scale.x == 0.85f && t.scale.y == 0.85f && t.scale.z == 0.85f && t.rotation.y == 90 && t.rotation.z == -35
                && t.translation.x == 0 && t.translation.z == -0.21875f;
    }

    private static boolean isBlocking(LivingEntity entity) {
        return entity instanceof PlayerEntity player && player.getItemUseTimer() > 0 && player.getItemInUse() != null
                && player.getItemInUse().getUseAction() == UseAction.BLOCK;
    }

    /** 1.7 didn't turn a blocking arm inwards; the item was turned instead. */
    public boolean straightArm() {
        return active() && thirdPerson.on();
    }

    // --- Body ---

    public float eyeHeight(float vanilla, float tickDelta) {
        if (!active() || !sneaking.on() || mc.getCamera() != mc.player || mc.player.isSleeping()) return vanilla;
        return 1.62f - glide.at(tickDelta);
    }

    public boolean redArmour() {
        return active() && redArmour.on();
    }

    /** The tick the hearts flash until. They're bright while that's three to five ticks away, or nine to eleven, and so on. */
    public long heartsFlashUntil(long vanilla, int now) {
        if (!active() || !hearts.on() || !(mc.getCamera() instanceof PlayerEntity player)) return vanilla;
        int left = player.invulnerableTimer;
        return left >= 10 && left / 3 % 2 == 1 ? now + 3 : now;
    }
}
