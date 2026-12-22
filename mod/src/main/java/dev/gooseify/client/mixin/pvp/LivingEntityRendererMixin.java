package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(LivingEntityRenderer.class)
public class LivingEntityRendererMixin {
    private static final String GOOSEIFY$TINT = "setupOverlayColor(Lnet/minecraft/entity/living/LivingEntity;FZ)Z";
    private static final String GOOSEIFY$PUT = "Ljava/nio/FloatBuffer;put(F)Ljava/nio/FloatBuffer;";

    @ModifyArg(method = GOOSEIFY$TINT, at = @At(value = "INVOKE", target = GOOSEIFY$PUT, ordinal = 0))
    private float gooseify$red(float value) {
        return PvpMods.HIT_COLOUR.channel(0, value);
    }

    @ModifyArg(method = GOOSEIFY$TINT, at = @At(value = "INVOKE", target = GOOSEIFY$PUT, ordinal = 1))
    private float gooseify$green(float value) {
        return PvpMods.HIT_COLOUR.channel(1, value);
    }

    @ModifyArg(method = GOOSEIFY$TINT, at = @At(value = "INVOKE", target = GOOSEIFY$PUT, ordinal = 2))
    private float gooseify$blue(float value) {
        return PvpMods.HIT_COLOUR.channel(2, value);
    }

    @ModifyArg(method = GOOSEIFY$TINT, at = @At(value = "INVOKE", target = GOOSEIFY$PUT, ordinal = 3))
    private float gooseify$strength(float value) {
        return PvpMods.HIT_COLOUR.channel(3, value);
    }

    @ModifyReturnValue(method = "shouldRenderNameTag(Lnet/minecraft/entity/living/LivingEntity;)Z", at = @At("RETURN"))
    private boolean gooseify$ownName(boolean shown, @Local(argsOnly = true) LivingEntity entity) {
        return shown || PvpMods.NAMETAGS.showsOwn(entity);
    }

    @ModifyArg(method = "renderNameTag(Lnet/minecraft/entity/living/LivingEntity;DDD)V", index = 3, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/vertex/BufferBuilder;color(FFFF)Lnet/minecraft/client/render/vertex/BufferBuilder;"))
    private float gooseify$nameBackground(float alpha) {
        return PvpMods.NAMETAGS.background(alpha);
    }
}
