package dev.gooseify.client.mixin.pvp;

import net.minecraft.client.entity.particle.CriticalHitParticle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CriticalHitParticle.class)
public interface CriticalHitParticleAccessor {
    @Accessor("baseScale")
    float gooseify$baseScale();

    @Accessor("baseScale")
    void gooseify$setBaseScale(float scale);
}
