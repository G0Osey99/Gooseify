package dev.gooseify.client.mixin.replay;

import dev.gooseify.client.replay.Playback;
import net.minecraft.client.TickTimer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TickTimer.class)
public class TickTimerMixin {
    /** A replay has a clock of its own, and does its own ticks by it. */
    @Inject(method = "advance", at = @At("HEAD"), cancellable = true)
    private void gooseify$replay(CallbackInfo ci) {
        if (!Playback.on()) return;
        Playback.frame((TickTimer) (Object) this);
        ci.cancel();
    }
}
