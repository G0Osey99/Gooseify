package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.module.pvp.PvpMods;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Argentum draws the glint on icons itself. Without it, or if it changes, icons just keep the usual colour. */
@Pseudo
@Mixin(targets = "dev.rdh.argentum.impl.render.gui.hud.item.GuiItemGlints")
public class ArgentumIconGlintMixin {
    @WrapOperation(method = "flush", require = 0, at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/client/render/platform/GlStateManager;color4f(FFFF)V"))
    private static void gooseify$colour(float r, float g, float b, float a, Operation<Void> original) {
        original.call(PvpMods.GLINT.channel(16, r), PvpMods.GLINT.channel(8, g), PvpMods.GLINT.channel(0, b), a);
    }
}
