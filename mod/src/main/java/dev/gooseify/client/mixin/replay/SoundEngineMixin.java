package dev.gooseify.client.mixin.replay;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.gooseify.client.replay.Playback;
import net.minecraft.client.sound.SoundCategory;
import net.minecraft.client.sound.system.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(SoundEngine.class)
public class SoundEngineMixin {
    /** A replay's viewer has a volume for the game, beside those of the other apps. Not for clicks on its own buttons. */
    @ModifyReturnValue(method = "getVolume(Lnet/minecraft/client/sound/SoundCategory;)F", at = @At("RETURN"))
    private float gooseify$quieter(float volume, SoundCategory category) {
        return category == null || category == SoundCategory.MASTER ? volume : volume * Playback.loudness();
    }
}
