package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.sugar.Local;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.render.ItemInHandRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.item.UseAction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public class ItemInHandRendererMixin {
    private static final String GOOSEIFY$TRANSFORM = "Lnet/minecraft/client/render/ItemInHandRenderer;applyFirstPersonTransform(FF)V";

    @Shadow
    private ItemStack itemInHand;

    @Inject(method = "renderInFirstPerson", at = @At(value = "INVOKE", shift = At.Shift.AFTER, target = "Lnet/minecraft/client/render/platform/GlStateManager;pushMatrix()V"))
    private void gooseify$move(float tickDelta, CallbackInfo ci) {
        PvpMods.HELD_ITEM.move(itemInHand);
    }

    @Inject(method = "renderInFirstPerson", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/ItemInHandRenderer;render(Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/resource/model/ModelTransformations$Type;)V"))
    private void gooseify$resize(float tickDelta, CallbackInfo ci) {
        PvpMods.HELD_ITEM.resize(itemInHand);
    }

    @ModifyArg(method = "renderInFirstPerson", index = 1, at = @At(value = "INVOKE", ordinal = 1, target = GOOSEIFY$TRANSFORM))
    private float gooseify$eating(float swing, @Local(argsOnly = true) float tickDelta) {
        return Math.max(swing, PvpMods.OLD_ANIMATIONS.swingWhile(UseAction.EAT, tickDelta));
    }

    @ModifyArg(method = "renderInFirstPerson", index = 1, at = @At(value = "INVOKE", ordinal = 2, target = GOOSEIFY$TRANSFORM))
    private float gooseify$blocking(float swing, @Local(argsOnly = true) float tickDelta) {
        return Math.max(swing, PvpMods.OLD_ANIMATIONS.swingWhile(UseAction.BLOCK, tickDelta));
    }

    @ModifyArg(method = "renderInFirstPerson", index = 1, at = @At(value = "INVOKE", ordinal = 3, target = GOOSEIFY$TRANSFORM))
    private float gooseify$drawing(float swing, @Local(argsOnly = true) float tickDelta) {
        return Math.max(swing, PvpMods.OLD_ANIMATIONS.swingWhile(UseAction.BOW, tickDelta));
    }

    @ModifyArg(method = "renderOnFireEffect", index = 1, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/platform/GlStateManager;translatef(FFF)V"))
    private float gooseify$fire(float y) {
        return y - PvpMods.OVERLAYS.fireDrop();
    }

    @Inject(method = "renderInWaterEffect", at = @At("HEAD"), cancellable = true)
    private void gooseify$water(float tickDelta, CallbackInfo ci) {
        if (PvpMods.OVERLAYS.hidesWater()) ci.cancel();
    }
}
