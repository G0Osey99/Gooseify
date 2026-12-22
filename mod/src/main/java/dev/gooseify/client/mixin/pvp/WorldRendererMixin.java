package dev.gooseify.client.mixin.pvp;

import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.world.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
public class WorldRendererMixin {
    @Inject(method = "renderBlockOutline", at = @At("HEAD"), cancellable = true)
    private void gooseify$blockOutline(PlayerEntity camera, HitResult hit, int mode, float tickDelta, CallbackInfo ci) {
        if (mode != 0 || hit.type != HitResult.Type.BLOCK || !PvpMods.BLOCK_OUTLINE.active()) return;
        PvpMods.BLOCK_OUTLINE.render(camera, hit, tickDelta);
        ci.cancel();
    }
}
