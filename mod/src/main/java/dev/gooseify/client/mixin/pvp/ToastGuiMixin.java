package dev.gooseify.client.mixin.pvp;

import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.gui.ToastGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ToastGui.class)
public class ToastGuiMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void gooseify$achievements(CallbackInfo ci) {
        if (PvpMods.INTERFACE.hidesAchievements()) ci.cancel();
    }
}
