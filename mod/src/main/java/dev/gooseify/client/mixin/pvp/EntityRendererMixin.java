package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.entity.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(EntityRenderer.class)
public class EntityRendererMixin {
    private static final String GOOSEIFY$NAME = "renderNameTag(Lnet/minecraft/entity/Entity;Ljava/lang/String;DDDI)V";

    @ModifyArg(method = GOOSEIFY$NAME, index = 3, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/vertex/BufferBuilder;color(FFFF)Lnet/minecraft/client/render/vertex/BufferBuilder;"))
    private float gooseify$nameBackground(float alpha) {
        return PvpMods.NAMETAGS.background(alpha);
    }

    /** The second time the name is drawn, which is the part that isn't seen through walls. */
    @WrapOperation(method = GOOSEIFY$NAME, at = @At(value = "INVOKE", ordinal = 1, target = "Lnet/minecraft/client/render/TextRenderer;draw(Ljava/lang/String;III)I"))
    private int gooseify$nameShadow(TextRenderer text, String name, int x, int y, int argb, Operation<Integer> original) {
        return PvpMods.NAMETAGS.shadow() ? text.drawWithShadow(name, x, y, argb) : original.call(text, name, x, y, argb);
    }
}
