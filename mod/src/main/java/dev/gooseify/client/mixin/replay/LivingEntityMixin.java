package dev.gooseify.client.mixin.replay;

import dev.gooseify.client.replay.Playback;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public class LivingEntityMixin {
    /** The camera of a replay isn't there for anything else, or it would stop the arrows of whoever it looks through. */
    @Inject(method = "hasCollision", at = @At("HEAD"), cancellable = true)
    private void gooseify$camera(CallbackInfoReturnable<Boolean> cir) {
        if (Playback.on() && (Object) this == Minecraft.getInstance().player) cir.setReturnValue(false);
    }
}
