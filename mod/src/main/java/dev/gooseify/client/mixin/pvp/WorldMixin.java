package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(World.class)
public class WorldMixin {
    @Shadow
    @Final
    public boolean isClient;

    @ModifyExpressionValue(method = "getTimeOfDay(F)F", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/WorldData;getTimeOfDay()J"))
    private long gooseify$time(long time) {
        return isClient ? PvpMods.TIME_CHANGER.time(time) : time;
    }

    @ModifyReturnValue(method = "getRain", at = @At("RETURN"))
    private float gooseify$rain(float rain) {
        return isClient && PvpMods.WEATHER.clearSky() ? 0 : rain;
    }
}
