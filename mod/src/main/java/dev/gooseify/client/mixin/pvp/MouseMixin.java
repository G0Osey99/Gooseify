package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
public class MouseMixin {
    @Inject(method = "lock", at = @At("HEAD"))
    private void gooseify$taken(CallbackInfo ci) {
        PvpMods.INTERFACE.cursorTaken();
    }

    @WrapWithCondition(method = "unlock", at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Mouse;setCursorPosition(II)V"))
    private boolean gooseify$middle(int x, int y) {
        return !PvpMods.INTERFACE.keepsCursor();
    }
}
