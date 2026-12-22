package dev.gooseify.client.mixin;

import dev.gooseify.client.ui.Menu;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.GameMenuScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameMenuScreen.class)
public abstract class GameMenuScreenMixin extends Screen {
    @Unique
    private static final int GOOSEIFY$MODS = 71890;

    /** In the row Minecraft leaves empty in the middle of its pause menu. */
    @Inject(method = "init", at = @At("TAIL"))
    private void gooseify$addButton(CallbackInfo ci) {
        buttons.add(new ButtonWidget(GOOSEIFY$MODS, width / 2 - 100, height / 4 + 56, "Mods and HUDs"));
    }

    @Inject(method = "buttonClicked", at = @At("HEAD"))
    private void gooseify$openMenu(ButtonWidget button, CallbackInfo ci) {
        if (button.id == GOOSEIFY$MODS) minecraft.openScreen(new Menu(this));
    }
}
