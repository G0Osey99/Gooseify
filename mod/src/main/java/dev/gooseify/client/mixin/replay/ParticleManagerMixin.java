package dev.gooseify.client.mixin.replay;

import dev.gooseify.client.replay.Playback;
import net.minecraft.client.ParticleManager;
import net.minecraft.client.entity.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleManager.class)
public class ParticleManagerMixin {
    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void gooseify$quiet(Particle particle, CallbackInfo ci) {
        if (Playback.isQuiet()) ci.cancel();
    }
}
