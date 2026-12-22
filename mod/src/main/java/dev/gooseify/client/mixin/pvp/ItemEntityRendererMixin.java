package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.render.entity.ItemEntityRenderer;
import net.minecraft.client.render.model.block.BakedModel;
import net.minecraft.client.resource.model.ModelTransformations;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemEntityRenderer.class)
public class ItemEntityRendererMixin {
    @ModifyExpressionValue(method = "applyItemBobbing", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/math/MathHelper;sin(F)F"))
    private float gooseify$bob(float up) {
        return PvpMods.ITEM_DROPS.bob(up);
    }

    @Inject(method = "applyItemBobbing", at = @At(value = "INVOKE", ordinal = 0, shift = At.Shift.AFTER, target = "Lnet/minecraft/client/render/platform/GlStateManager;translatef(FFF)V"))
    private void gooseify$size(CallbackInfoReturnable<Integer> cir, @Local(argsOnly = true) BakedModel model) {
        if (PvpMods.ITEM_DROPS.active()) PvpMods.ITEM_DROPS.scale(model.getTransformations().get(ModelTransformations.Type.GROUND).scale.y / 4);
    }

    @ModifyArg(method = "applyItemBobbing", index = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/platform/GlStateManager;rotatef(FFFF)V"))
    private float gooseify$turn(float degrees, @Local(argsOnly = true) BakedModel model) {
        return PvpMods.ITEM_DROPS.turn(degrees, model.isGui3d());
    }
}
