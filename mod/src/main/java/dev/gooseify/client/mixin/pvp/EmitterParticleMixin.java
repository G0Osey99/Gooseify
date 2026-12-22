package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.entity.particle.EmitterParticle;
import net.minecraft.entity.particle.ParticleType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EmitterParticle.class)
public class EmitterParticleMixin {
    @Shadow
    private ParticleType type;

    @ModifyExpressionValue(method = "tick", at = @At(value = "CONSTANT", args = "intValue=16"))
    private int gooseify$count(int count) {
        return PvpMods.PARTICLES.count(count, type);
    }
}
