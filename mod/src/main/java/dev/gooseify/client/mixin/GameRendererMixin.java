package dev.gooseify.client.mixin;

import dev.gooseify.client.module.Modules;
import dev.gooseify.client.replay.Playback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "render(FJ)V", at = @At("HEAD"))
    private void gooseify$frame(float tickDelta, long startTime, CallbackInfo ci) {
        if (Minecraft.getInstance().world != null && !Playback.on()) Modules.frame(tickDelta);
    }
}
