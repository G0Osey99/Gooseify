package dev.gooseify.client.mixin.pvp;

import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.gui.screen.menu.GameMenuScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameMenuScreen.class)
public class GameMenuScreenMixin {
    @Inject(method = "buttonClicked", at = @At("HEAD"), cancellable = true)
    private void gooseify$disconnect(ButtonWidget button, CallbackInfo ci) {
        if (button.id != 1 || !PvpMods.INTERFACE.asksToDisconnect()) return;
        button.message = "Click again to disconnect";
        ci.cancel();
    }
}
