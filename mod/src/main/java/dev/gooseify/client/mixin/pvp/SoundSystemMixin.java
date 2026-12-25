package dev.gooseify.client.mixin.pvp;

import dev.gooseify.client.module.pvp.SoundFiles;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import paulscode.sound.SoundSystem;

@Mixin(targets = "net.minecraft.client.sound.system.SoundEngine$System")
public class SoundSystemMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void gooseify$started(CallbackInfo ci) {
        SoundFiles.use((SoundSystem) (Object) this);
    }
}
