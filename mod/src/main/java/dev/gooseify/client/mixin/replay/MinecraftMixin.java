package dev.gooseify.client.mixin.replay;

import dev.gooseify.client.replay.Filming;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    /** What moves by the clock and not by ticks, like the shine on an enchanted sword, has to keep to the clip's. */
    @Inject(method = "getTime", at = @At("HEAD"), cancellable = true)
    private static void gooseify$clock(CallbackInfoReturnable<Long> cir) {
        if (Filming.on()) cir.setReturnValue(Filming.clock());
    }

    /** No waiting between frames, not even with the window in the background. */
    @Inject(method = "isFramerateValid", at = @At("HEAD"), cancellable = true)
    private void gooseify$noLimit(CallbackInfoReturnable<Boolean> cir) {
        if (Filming.on()) cir.setReturnValue(false);
    }
}
