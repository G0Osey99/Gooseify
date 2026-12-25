package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.gooseify.client.hypixel.HypixelMods;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.render.Culler;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.world.WorldRenderer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.particle.ParticleType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    private static final String GOOSEIFY$TURN = "Lnet/minecraft/client/entity/living/player/LocalClientPlayerEntity;updateLocalPlayerCamera(FF)V";

    // --- Each frame ---

    @Inject(method = "render(FJ)V", at = @At("HEAD"))
    private void gooseify$freelook(float tickDelta, long startTime, CallbackInfo ci) {
        PvpMods.FREELOOK.update();
    }

    @WrapOperation(method = "render(FJ)V", at = @At(value = "INVOKE", target = GOOSEIFY$TURN))
    private void gooseify$turn(LocalClientPlayerEntity player, float x, float y, Operation<Void> original) {
        float slower = PvpMods.ZOOM.mouse();
        if (!PvpMods.FREELOOK.turn(x * slower, y * slower)) original.call(player, x * slower, y * slower);
    }

    @ModifyExpressionValue(method = {"render(FJ)V", "tick"}, at = @At(value = "FIELD", target = "Lnet/minecraft/client/options/GameOptions;smoothCamera:Z"))
    private boolean gooseify$cinematic(boolean on) {
        return on || PvpMods.ZOOM.cinematic();
    }

    @Inject(method = "render(FJ)V", at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V", args = "ldc=gui"))
    private void gooseify$motionBlur(float tickDelta, long startTime, CallbackInfo ci) {
        PvpMods.MOTION_BLUR.render();
    }

    // --- Camera ---

    @ModifyReturnValue(method = "getFov", at = @At("RETURN"))
    private float gooseify$zoom(float fov, @Local(argsOnly = true) boolean world) {
        return world ? PvpMods.ZOOM.fov(fov) : fov;
    }

    @ModifyExpressionValue(method = "applyHurtCam", at = @At(value = "CONSTANT", args = "floatValue=14.0"))
    private float gooseify$hurtCamera(float degrees) {
        return PvpMods.HURT_CAMERA.tilt(degrees);
    }

    @WrapWithCondition(method = "setupCamera", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;applyViewBobbing(F)V"))
    private boolean gooseify$worldBobs(GameRenderer renderer, float tickDelta) {
        return !PvpMods.VIEW_BOBBING.stillWorld();
    }

    @WrapWithCondition(method = "renderItemInHand", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/GameRenderer;applyViewBobbing(F)V"))
    private boolean gooseify$handBobs(GameRenderer renderer, float tickDelta) {
        return !PvpMods.VIEW_BOBBING.stillHand();
    }

    @ModifyExpressionValue(method = "transformCamera", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;getEyeHeight()F"))
    private float gooseify$sneaking(float height, @Local(argsOnly = true) float tickDelta) {
        return PvpMods.OLD_ANIMATIONS.eyeHeight(height, tickDelta);
    }

    @ModifyExpressionValue(method = "transformCamera", at = {
            @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;yaw:F"),
            @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;lastYaw:F")})
    private float gooseify$lookYaw(float yaw) {
        return PvpMods.FREELOOK.yaw(yaw);
    }

    @ModifyExpressionValue(method = "transformCamera", at = {
            @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;pitch:F"),
            @At(value = "FIELD", target = "Lnet/minecraft/entity/Entity;lastPitch:F")})
    private float gooseify$lookPitch(float pitch) {
        return PvpMods.FREELOOK.pitch(pitch);
    }

    // --- World ---

    /** Once everything in the world is drawn, stained glass included. */
    @Inject(method = "render(IFJ)V", at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/util/profiler/Profiler;swap(Ljava/lang/String;)V", args = "ldc=hand"))
    private void gooseify$overWorld(int pass, float tickDelta, long limit, CallbackInfo ci) {
        HypixelMods.HEIGHT_LIMIT.renderBlocks(tickDelta);
        PvpMods.WAYPOINTS.render(tickDelta);
    }

    @Inject(method = "renderWorld", at = @At("HEAD"))
    private void gooseify$worldStarts(float tickDelta, long limit, CallbackInfo ci) {
        PvpMods.WEATHER.drawing(true);
    }

    @Inject(method = "renderWorld", at = @At("RETURN"))
    private void gooseify$worldEnds(float tickDelta, long limit, CallbackInfo ci) {
        PvpMods.WEATHER.drawing(false);
    }

    @ModifyExpressionValue(method = "updateLightMap", at = @At(value = "FIELD", target = "Lnet/minecraft/client/options/GameOptions;gamma:F"))
    private float gooseify$fullbright(float gamma) {
        return PvpMods.FULLBRIGHT.gamma(gamma);
    }

    @WrapOperation(method = "render(IFJ)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/world/WorldRenderer;renderEntities(Lnet/minecraft/entity/Entity;Lnet/minecraft/client/render/Culler;F)V"))
    private void gooseify$hitboxes(WorldRenderer world, Entity camera, Culler culler, float tickDelta, Operation<Void> original) {
        boolean on = PvpMods.HITBOXES.active();
        if (on) PvpMods.HITBOXES.begin();
        original.call(world, camera, culler, tickDelta);
        if (on) PvpMods.HITBOXES.render();
    }

    @Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
    private void gooseify$rain(float tickDelta, CallbackInfo ci) {
        if (PvpMods.WEATHER.hidesRain()) ci.cancel();
    }

    @Inject(method = "tickRain", at = @At("HEAD"), cancellable = true)
    private void gooseify$rainSound(CallbackInfo ci) {
        if (PvpMods.WEATHER.hidesSound()) ci.cancel();
    }

    @WrapWithCondition(method = "tickRain", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/world/ClientWorld;addParticle(Lnet/minecraft/entity/particle/ParticleType;DDDDDD[I)V"))
    private boolean gooseify$splashes(ClientWorld world, ParticleType type, double x, double y, double z, double dx, double dy, double dz, int[] more) {
        return !PvpMods.WEATHER.hidesRain();
    }
}
