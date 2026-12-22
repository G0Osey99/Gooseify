package dev.gooseify.client.mixin;

import net.minecraft.client.gui.ToastGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** "Press E to open your inventory" stays over the corner on every new server until you do. Nobody here needs it. */
@Mixin(ToastGui.class)
public class ToastGuiMixin {
    @Inject(method = "setTutorial", at = @At("HEAD"), cancellable = true)
    private void gooseify$noTip(CallbackInfo ci) {
        ci.cancel();
    }
}
