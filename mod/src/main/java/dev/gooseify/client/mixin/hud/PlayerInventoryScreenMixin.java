package dev.gooseify.client.mixin.hud;

import dev.gooseify.client.module.hud.HudMods;
import net.minecraft.client.gui.screen.game.inventory.InventoryMenuScreen;
import net.minecraft.client.gui.screen.game.inventory.PlayerInventoryScreen;
import net.minecraft.inventory.menu.InventoryMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerInventoryScreen.class)
public abstract class PlayerInventoryScreenMixin extends InventoryMenuScreen {
    @Shadow
    private boolean hasStatusEffect;

    private PlayerInventoryScreenMixin(InventoryMenu menu) {
        super(menu);
    }

    /** Lays the inventory out as it is without effects: in the middle, with no list beside it. */
    @Inject(method = "checkStatusEffects", at = @At("HEAD"), cancellable = true)
    private void gooseify$noEffects(CallbackInfo ci) {
        if (!HudMods.EFFECTS.hidesInventoryList()) return;
        x = (width - backgroundWidth) / 2;
        hasStatusEffect = false;
        ci.cancel();
    }
}
