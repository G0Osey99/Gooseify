package dev.gooseify.dev.mixin;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts;
import dev.gooseify.dev.Labels;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Canvas.class, remap = false)
public abstract class HarnessCanvasMixin {
    @Shadow
    private float ox;
    @Shadow
    private float oy;
    @Shadow
    private float scale;

    @Shadow
    public abstract boolean inClip(float px, float py);

    @Inject(method = "draw", at = @At("HEAD"))
    private void dev$label(String text, float x, float centreY, float size, Fonts.Weight weight, int argb, boolean oneColour, CallbackInfoReturnable<Float> cir) {
        float px = ox + x * scale, py = oy + centreY * scale;
        if (text != null && !text.isEmpty() && inClip(px, py)) Labels.drawn(text, px, py);
    }
}
