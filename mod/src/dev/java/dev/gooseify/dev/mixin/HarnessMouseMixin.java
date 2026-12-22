package dev.gooseify.dev.mixin;

import dev.gooseify.dev.Harness;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
public class HarnessMouseMixin {
    @Shadow
    public int x;
    @Shadow
    public int y;

    @Inject(method = "tick", at = @At("TAIL"))
    private void dev$turn(CallbackInfo ci) {
        x += Harness.turnX;
        y += Harness.turnY;
        Harness.turnX = Harness.turnY = 0;
    }
}
