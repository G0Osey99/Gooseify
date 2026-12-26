package dev.gooseify.dev.mixin;

import dev.gooseify.dev.Harness;
import net.minecraft.client.sound.instance.SoundInstance;
import net.minecraft.client.sound.system.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundEngine.class)
public class HarnessSoundEngineMixin {
    @Inject(method = "play", at = @At("HEAD"))
    private void dev$heard(SoundInstance sound, CallbackInfo ci) {
        Harness.heard(sound);
    }
}
