package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LocalClientPlayerEntity.class)
public class LocalClientPlayerEntityMixin {
    @ModifyExpressionValue(method = "mobTick", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/options/KeyBinding;isPressed()Z"))
    private boolean gooseify$sprintKey(boolean pressed) {
        return pressed || PvpMods.TOGGLE_SPRINT.holding();
    }
}
