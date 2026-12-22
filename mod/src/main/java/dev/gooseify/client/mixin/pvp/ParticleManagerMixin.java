package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.ParticleManager;
import net.minecraft.client.entity.particle.CriticalHitParticle;
import net.minecraft.client.entity.particle.Particle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ParticleManager.class)
public class ParticleManagerMixin {
    @ModifyReturnValue(method = "addParticle", at = @At("RETURN"))
    private Particle gooseify$size(Particle particle, @Local(argsOnly = true) int type) {
        if (particle instanceof CriticalHitParticle) {
            float size = PvpMods.PARTICLES.size(type);
            CriticalHitParticleAccessor critical = (CriticalHitParticleAccessor) particle;
            if (size != 1) critical.gooseify$setBaseScale(critical.gooseify$baseScale() * size);
        }
        return particle;
    }

    @Inject(method = "addBlockMiningParticles*", at = @At("HEAD"), cancellable = true)
    private void gooseify$blocks(CallbackInfo ci) {
        if (PvpMods.PARTICLES.hidesBlocks()) ci.cancel();
    }
}
