package dev.gooseify.client.mixin;

import dev.gooseify.client.ui.CleanMenus;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
public class ScreenMixin {
    /** Instead of dirt, while connecting and wherever else there's no world to see behind a screen. */
    @Inject(method = "drawBackgroundTexture", at = @At("HEAD"), cancellable = true)
    private void gooseify$backdrop(int offset, CallbackInfo ci) {
        if (!CleanMenus.on()) return;
        CleanMenus.backdrop();
        ci.cancel();
    }
}
