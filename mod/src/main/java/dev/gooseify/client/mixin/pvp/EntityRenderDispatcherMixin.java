package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.render.Culler;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public class EntityRenderDispatcherMixin {
    @ModifyExpressionValue(method = "prepare", at = {
            @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;yaw:F"),
            @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;lastYaw:F")})
    private float gooseify$lookYaw(float yaw) {
        return PvpMods.FREELOOK.yaw(yaw);
    }

    @ModifyExpressionValue(method = "prepare", at = {
            @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;pitch:F"),
            @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;lastPitch:F")})
    private float gooseify$lookPitch(float pitch) {
        return PvpMods.FREELOOK.pitch(pitch);
    }

    @ModifyExpressionValue(method = "render(Lnet/minecraft/entity/Entity;DDDFFZ)Z", at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/entity/EntityRenderDispatcher;renderHitboxes:Z"))
    private boolean gooseify$showHitboxes(boolean on) {
        return on || PvpMods.HITBOXES.active();
    }

    @WrapOperation(method = "render(Lnet/minecraft/entity/Entity;DDDFFZ)Z", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/entity/EntityRenderDispatcher;renderHitbox(Lnet/minecraft/entity/Entity;DDDFF)V"))
    private void gooseify$hitbox(EntityRenderDispatcher dispatcher, Entity entity, double x, double y, double z, float yaw, float tickDelta, Operation<Void> original) {
        if (PvpMods.HITBOXES.active()) PvpMods.HITBOXES.note(entity, x, y, z, tickDelta);
        else original.call(dispatcher, entity, x, y, z, yaw, tickDelta);
    }

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void gooseify$far(Entity entity, Culler culler, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
        if (PvpMods.PERFORMANCE.hides(entity, x, y, z)) cir.setReturnValue(false);
    }
}
