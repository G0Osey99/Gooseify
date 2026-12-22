package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.render.model.entity.HumanoidModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(HumanoidModel.class)
public class HumanoidModelMixin {
    /** A blocking arm. */
    @ModifyExpressionValue(method = "setupAnimation", at = @At(value = "CONSTANT", args = "floatValue=-0.5235988"))
    private float gooseify$blockingArm(float yaw) {
        return PvpMods.OLD_ANIMATIONS.straightArm() ? 0 : yaw;
    }
}
