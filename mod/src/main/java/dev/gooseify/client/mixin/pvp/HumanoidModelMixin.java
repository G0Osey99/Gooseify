package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.gooseify.client.module.pvp.PvpMods;
import dev.gooseify.client.module.pvp.SkinLayers;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.HumanoidModel;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(HumanoidModel.class)
public class HumanoidModelMixin {
    @Shadow
    public ModelPart hat;

    /** A blocking arm. */
    @ModifyExpressionValue(method = "setupAnimation", at = @At(value = "CONSTANT", args = "floatValue=-0.5235988"))
    private float gooseify$blockingArm(float yaw) {
        return PvpMods.OLD_ANIMATIONS.straightArm() ? 0 : yaw;
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/model/ModelPart;render(F)V"))
    private void gooseify$hat(ModelPart part, float scale, Operation<Void> original, @Local(argsOnly = true) Entity entity) {
        boolean ours = part == hat && (Object) this instanceof PlayerModel && PvpMods.SKIN_LAYERS.draw(SkinLayers.Layer.HAT, part, entity, scale);
        if (!ours) original.call(part, scale);
    }
}
