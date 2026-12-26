package dev.gooseify.client.mixin.replay;

import dev.gooseify.client.replay.Playback;
import dev.gooseify.client.replay.Recorder;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "renderWorld(FJ)V", at = @At("HEAD"))
    private void gooseify$seen(float tickDelta, long until, CallbackInfo ci) {
        Recorder.frame(tickDelta);
    }

    /** The hand keeps its own. */
    @Inject(method = "getFov", at = @At("HEAD"), cancellable = true)
    private void gooseify$fov(float tickDelta, boolean world, CallbackInfoReturnable<Float> cir) {
        if (world && Playback.on()) cir.setReturnValue(Playback.fov());
    }

    /** Nothing is aimed at in a replay. */
    @Inject(method = "pick", at = @At("HEAD"), cancellable = true)
    private void gooseify$pick(float tickDelta, CallbackInfo ci) {
        if (Playback.on()) ci.cancel();
    }
}
