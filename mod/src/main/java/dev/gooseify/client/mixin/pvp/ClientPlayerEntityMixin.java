package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientPlayerEntity.class)
public class ClientPlayerEntityMixin {
    @ModifyReturnValue(method = "getFovModifier", at = @At("RETURN"))
    private float gooseify$fov(float modifier) {
        return PvpMods.FOV.modifier(modifier, (ClientPlayerEntity) (Object) this);
    }
}
