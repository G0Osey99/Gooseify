package dev.gooseify.client.mixin.replay;

import dev.gooseify.client.replay.Playback;
import net.minecraft.entity.living.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerEntity.class)
public class PlayerEntityMixin {
    /** The same as in {@link EntityMixin}. The one who recorded it saw their own team. */
    @Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true)
    private void gooseify$unseen(PlayerEntity viewer, CallbackInfoReturnable<Boolean> cir) {
        if (Playback.on()) cir.setReturnValue(Playback.isUnseen((PlayerEntity) (Object) this));
    }
}
