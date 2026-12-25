package dev.gooseify.dev.mixin;

import dev.gooseify.client.replay.Playback;
import dev.gooseify.dev.Harness;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class HarnessMinecraftMixin {
    @Unique
    private static long last;

    @Inject(method = "tick", at = @At("TAIL"))
    private void dev$tick(CallbackInfo ci) {
        Harness.tick((Minecraft) (Object) this);
    }

    /** The frame is finished but not yet shown, so the back buffer holds exactly what the player will see. */
    @Inject(method = "updateDisplay", at = @At("HEAD"))
    private void dev$frame(CallbackInfo ci) {
        Harness.frame((Minecraft) (Object) this);
        // The game has no ticks of its own while a replay is on.
        if (!Playback.on() || System.nanoTime() - last < 50_000_000) return;
        last = System.nanoTime();
        Harness.tick((Minecraft) (Object) this);
    }
}
