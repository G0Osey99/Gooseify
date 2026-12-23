package dev.gooseify.client.mixin.pvp;

import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.PrimedTntRenderer;
import net.minecraft.entity.PrimedTntEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PrimedTntRenderer.class)
public abstract class PrimedTntRendererMixin extends EntityRenderer<PrimedTntEntity> {
    protected PrimedTntRendererMixin(EntityRenderDispatcher dispatcher) {
        super(dispatcher);
    }

    @Inject(method = "render(Lnet/minecraft/entity/PrimedTntEntity;DDDFF)V", at = @At("TAIL"))
    private void gooseify$timer(PrimedTntEntity tnt, double x, double y, double z, float yaw, float tickDelta, CallbackInfo ci) {
        PvpMods.TNT_TIMER.draw(tnt, dispatcher, x, y, z, tickDelta);
    }
}
