package dev.gooseify.client.mixin.hud;

import dev.gooseify.client.module.hud.Hits;
import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerInteractionManager.class)
public class HudInteractionManagerMixin {
    @Inject(method = "attackEntity", at = @At("HEAD"))
    private void gooseify$attacked(PlayerEntity player, Entity target, CallbackInfo ci) {
        Hits.attacked(target);
    }
}
