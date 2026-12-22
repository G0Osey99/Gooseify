package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.render.entity.ItemRenderer;
import net.minecraft.client.render.model.block.BakedModel;
import net.minecraft.client.resource.model.ModelTransformations;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemRenderer.class)
public class ItemRendererMixin {
    private static final String GOOSEIFY$HELD = "renderItemInHand(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/living/LivingEntity;Lnet/minecraft/client/resource/model/ModelTransformations$Type;)V";

    @Inject(method = GOOSEIFY$HELD, at = @At("HEAD"))
    private void gooseify$holder(ItemStack stack, LivingEntity entity, ModelTransformations.Type type, CallbackInfo ci) {
        PvpMods.OLD_ANIMATIONS.holder(entity);
    }

    @Inject(method = GOOSEIFY$HELD, at = @At("RETURN"))
    private void gooseify$noHolder(ItemStack stack, LivingEntity entity, ModelTransformations.Type type, CallbackInfo ci) {
        PvpMods.OLD_ANIMATIONS.holder(null);
    }

    @WrapOperation(method = "renderItemInHand(Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/render/model/block/BakedModel;Lnet/minecraft/client/resource/model/ModelTransformations$Type;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/resource/model/ModelTransformations;apply(Lnet/minecraft/client/resource/model/ModelTransformations$Type;)V"))
    private void gooseify$place(ModelTransformations model, ModelTransformations.Type type, Operation<Void> original,
                                @Local(argsOnly = true) ItemStack stack, @Local(argsOnly = true) BakedModel baked) {
        if (!PvpMods.OLD_ANIMATIONS.place(stack, baked.isGui3d(), model, type)) original.call(model, type);
    }

    @ModifyExpressionValue(method = "renderEnchantmentGlint", at = @At(value = "CONSTANT", args = "intValue=-8372020"))
    private int gooseify$glint(int argb) {
        return PvpMods.GLINT.argb(argb);
    }
}
