package dev.gooseify.client.mixin;

import dev.gooseify.client.hypixel.StatsEngine;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalClientPlayerEntity.class)
public class LocalClientPlayerEntityMixin {
    @Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
    private void gooseify$ownCommands(String message, CallbackInfo ci) {
        if (StatsEngine.command(message)) ci.cancel();
    }
}
