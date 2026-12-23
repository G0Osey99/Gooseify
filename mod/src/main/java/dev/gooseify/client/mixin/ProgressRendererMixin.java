package dev.gooseify.client.mixin;

import dev.gooseify.client.ui.CleanMenus;
import net.minecraft.client.render.ProgressRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ProgressRenderer.class)
public class ProgressRendererMixin {
    @Shadow
    private String title;
    @Shadow
    private String stage;

    /** Over the dirt that Minecraft draws while it loads a world, just before it shows it. */
    @Inject(method = "progressStagePercentage", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/pipeline/RenderTarget;unbindWrite()V"))
    private void gooseify$waiting(int percentage, CallbackInfo ci) {
        if (CleanMenus.on()) CleanMenus.waiting(title, stage, percentage);
    }
}
