package dev.gooseify.client.mixin.replay;

import dev.gooseify.client.replay.Playback;
import net.minecraft.client.render.Culler;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void gooseify$inside(Entity entity, Culler view, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
        if (Playback.hides(entity)) cir.setReturnValue(false);
    }
}
