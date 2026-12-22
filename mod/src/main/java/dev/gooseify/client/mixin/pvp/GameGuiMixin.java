package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.gui.GuiElement;
import net.minecraft.client.render.Window;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameGui.class)
public class GameGuiMixin {
    @Shadow
    private int ticks;

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GameGui;drawTexture(IIIIII)V"))
    private void gooseify$crosshair(GameGui gui, int x, int y, int u, int v, int width, int height, Operation<Void> original) {
        if (!PvpMods.CROSSHAIR.active()) {
            original.call(gui, x, y, u, v, width, height);
            return;
        }
        PvpMods.CROSSHAIR.render();
        // The hearts and armour that come next expect the texture the crosshair was in.
        Minecraft.getInstance().getTextureManager().bind(GuiElement.ICONS_LOCATION);
    }

    @ModifyExpressionValue(method = "renderStatusBars", at = {
            @At(value = "FIELD", ordinal = 0, opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/gui/GameGui;lastHealthAnimationTime:J"),
            @At(value = "FIELD", ordinal = 1, opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/gui/GameGui;lastHealthAnimationTime:J")})
    private long gooseify$hearts(long until) {
        return PvpMods.OLD_ANIMATIONS.heartsFlashUntil(until, ticks);
    }

    @Inject(method = "renderPumpkinOverlay", at = @At("HEAD"), cancellable = true)
    private void gooseify$pumpkin(Window window, CallbackInfo ci) {
        if (PvpMods.OVERLAYS.hidesPumpkin()) ci.cancel();
    }

    /** The one for dark places. The world border's comes first and is left alone. */
    @WrapOperation(method = "renderVignette", at = @At(value = "INVOKE", ordinal = 1, target = "Lnet/minecraft/client/render/platform/GlStateManager;color4f(FFFF)V"))
    private void gooseify$vignette(float r, float g, float b, float a, Operation<Void> original) {
        float strength = PvpMods.OVERLAYS.vignette();
        original.call(r * strength, g * strength, b * strength, a);
    }

    @Inject(method = "renderSelectedItemName", at = @At("HEAD"), cancellable = true)
    private void gooseify$itemName(Window window, CallbackInfo ci) {
        if (PvpMods.INTERFACE.hidesItemName()) ci.cancel();
    }
}
