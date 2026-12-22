package dev.gooseify.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.ui.CleanMenus;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.TextRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ButtonWidget.class)
public abstract class ButtonWidgetMixin {
    @Shadow
    protected int width;
    @Shadow
    protected int height;
    @Shadow
    public int x;
    @Shadow
    public int y;
    @Shadow
    public boolean active;
    @Shadow
    protected boolean hovered;

    /** Vanilla draws the left half, then the right half. */
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/widget/ButtonWidget;drawTexture(IIIIII)V", ordinal = 0))
    private void gooseify$box(ButtonWidget self, int x, int y, int u, int v, int w, int h, Operation<Void> original) {
        if (CleanMenus.on()) CleanMenus.box(this.x, this.y, width, height, active, hovered);
        else original.call(self, x, y, u, v, w, h);
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/widget/ButtonWidget;drawTexture(IIIIII)V", ordinal = 1))
    private void gooseify$noSecondHalf(ButtonWidget self, int x, int y, int u, int v, int w, int h, Operation<Void> original) {
        if (!CleanMenus.on()) original.call(self, x, y, u, v, w, h);
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/widget/ButtonWidget;drawCenteredString(Lnet/minecraft/client/render/TextRenderer;Ljava/lang/String;III)V"))
    private void gooseify$label(ButtonWidget self, TextRenderer font, String text, int centreX, int textY, int colour, Operation<Void> original) {
        if (CleanMenus.on()) CleanMenus.label(text, x, y, width, height, active, hovered);
        else original.call(self, font, text, centreX, textY, colour);
    }
}
