package dev.gooseify.client.mixin.replay;

import net.minecraft.client.sound.system.SoundEngine;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.net.URL;

@Mixin(SoundEngine.class)
public interface SoundEngineInvoker {
    @Invoker("getSoundUrl")
    static URL gooseify$url(Identifier location) {
        throw new AssertionError();
    }
}
