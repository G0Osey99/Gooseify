package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.render.entity.layer.AbstractArmorLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractArmorLayer.class)
public class AbstractArmorLayerMixin {
    @ModifyReturnValue(method = "colorsWhenDamaged", at = @At("RETURN"))
    private boolean gooseify$red(boolean red) {
        return red || PvpMods.OLD_ANIMATIONS.redArmour();
    }

    @ModifyExpressionValue(method = "renderArmor", at = @At(value = "INVOKE", target = "Lnet/minecraft/item/ItemStack;hasEnchantments()Z"))
    private boolean gooseify$glint(boolean shines) {
        return shines && !PvpMods.GLINT.hidden();
    }

    @WrapOperation(method = "renderEnchantmentGlint", at = @At(value = "INVOKE", ordinal = 1, target = "Lnet/minecraft/client/render/platform/GlStateManager;color4f(FFFF)V"))
    private void gooseify$glintColour(float r, float g, float b, float a, Operation<Void> original) {
        original.call(PvpMods.GLINT.channel(16, r), PvpMods.GLINT.channel(8, g), PvpMods.GLINT.channel(0, b), a);
    }
}
