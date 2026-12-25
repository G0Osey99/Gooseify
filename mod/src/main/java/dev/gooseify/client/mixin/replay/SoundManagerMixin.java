package dev.gooseify.client.mixin.replay;

import dev.gooseify.client.replay.Playback;
import net.minecraft.client.sound.instance.SoundInstance;
import net.minecraft.client.sound.system.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundManager.class)
public class SoundManagerMixin {
    /** For a clip they go into the clip. And going through a minute of a replay at once would play a minute of sounds at once. */
    @Inject(method = "play(Lnet/minecraft/client/sound/instance/SoundInstance;)V", at = @At("HEAD"), cancellable = true)
    private void gooseify$quiet(SoundInstance sound, CallbackInfo ci) {
        if (Playback.takes(sound, 0)) ci.cancel();
    }

    @Inject(method = "play(Lnet/minecraft/client/sound/instance/SoundInstance;I)V", at = @At("HEAD"), cancellable = true)
    private void gooseify$quietLater(SoundInstance sound, int delay, CallbackInfo ci) {
        if (Playback.takes(sound, delay)) ci.cancel();
    }
}
