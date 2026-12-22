package dev.gooseify.client.mixin;

import dev.gooseify.client.Gooseify;
import net.minecraft.client.options.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyBinding.class)
public class KeyBindingMixin {
    /** Called for every press of any key or mouse button while playing, whether Minecraft uses it or not. */
    @Inject(method = "click", at = @At("HEAD"))
    private static void gooseify$press(int code, CallbackInfo ci) {
        Gooseify.keyPressed(code);
    }
}
