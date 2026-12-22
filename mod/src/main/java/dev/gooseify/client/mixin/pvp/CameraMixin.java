package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Camera.class)
public class CameraMixin {
    @ModifyExpressionValue(method = "setup", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/living/player/PlayerEntity;yaw:F"))
    private static float gooseify$lookYaw(float yaw) {
        return PvpMods.FREELOOK.yaw(yaw);
    }

    @ModifyExpressionValue(method = "setup", at = @At(value = "FIELD", target = "Lnet/minecraft/entity/living/player/PlayerEntity;pitch:F"))
    private static float gooseify$lookPitch(float pitch) {
        return PvpMods.FREELOOK.pitch(pitch);
    }
}
