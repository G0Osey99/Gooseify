package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.entity.living.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(KeyboardInput.class)
public class KeyboardInputMixin {
    @ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", ordinal = 5, target = "Lnet/minecraft/client/options/KeyBinding;isPressed()Z"))
    private boolean gooseify$sneakKey(boolean pressed) {
        return pressed || PvpMods.TOGGLE_SNEAK.holding();
    }
}
