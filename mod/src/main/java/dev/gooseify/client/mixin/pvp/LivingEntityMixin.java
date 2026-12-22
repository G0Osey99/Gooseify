package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.particle.ParticleType;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
public class LivingEntityMixin {
    @WrapWithCondition(method = "tickStatusEffects", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;addParticle(Lnet/minecraft/entity/particle/ParticleType;DDDDDD[I)V"))
    private boolean gooseify$potionBubbles(World world, ParticleType type, double x, double y, double z, double r, double g, double b, int[] more) {
        return (Object) this != Minecraft.getInstance().player || !PvpMods.PARTICLES.hidesOwnPotions();
    }
}
