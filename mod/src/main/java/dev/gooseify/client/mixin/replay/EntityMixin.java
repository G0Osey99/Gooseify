package dev.gooseify.client.mixin.replay;

import dev.gooseify.client.replay.Playback;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityMixin {
    @Shadow
    public abstract boolean isInvisible();

    /** Spectators see the invisible. A replay shows what there was to see. */
    @Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true)
    private void gooseify$unseen(PlayerEntity player, CallbackInfoReturnable<Boolean> cir) {
        if (Playback.on()) cir.setReturnValue(isInvisible());
    }
}
