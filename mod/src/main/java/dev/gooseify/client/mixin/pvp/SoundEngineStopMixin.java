package dev.gooseify.client.mixin.pvp;

import dev.gooseify.client.module.pvp.SoundFiles;
import net.minecraft.client.sound.system.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundEngine.class)
public class SoundEngineStopMixin {
    @Inject(method = "close", at = @At("HEAD"))
    private void gooseify$stopped(CallbackInfo ci) {
        SoundFiles.stopped();
    }
}
