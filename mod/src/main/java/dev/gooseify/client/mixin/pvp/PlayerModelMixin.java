package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.gooseify.client.module.pvp.PvpMods;
import dev.gooseify.client.module.pvp.SkinLayers.Layer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerModel.class)
public class PlayerModelMixin {
    @Shadow
    public ModelPart leftSleeve, rightSleeve, leftPants, rightPants, jacket;

    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/model/ModelPart;render(F)V"))
    private void gooseify$layers(ModelPart part, float scale, Operation<Void> original, @Local(argsOnly = true) Entity entity) {
        Layer layer = gooseify$layer(part);
        if (layer == null || !PvpMods.SKIN_LAYERS.draw(layer, part, entity, scale)) original.call(part, scale);
    }

    /** The player's own hand. */
    @WrapOperation(method = {"renderRightArm", "renderLeftArm"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/model/ModelPart;render(F)V"))
    private void gooseify$sleeve(ModelPart part, float scale, Operation<Void> original) {
        Layer layer = gooseify$layer(part);
        if (layer == null || !PvpMods.SKIN_LAYERS.draw(layer, part, Minecraft.getInstance().player, scale)) original.call(part, scale);
    }

    @Unique
    private Layer gooseify$layer(ModelPart part) {
        if (part == jacket) return Layer.JACKET;
        if (part == leftSleeve) return Layer.LEFT_SLEEVE;
        if (part == rightSleeve) return Layer.RIGHT_SLEEVE;
        if (part == leftPants) return Layer.LEFT_TROUSERS;
        if (part == rightPants) return Layer.RIGHT_TROUSERS;
        return null;
    }
}
