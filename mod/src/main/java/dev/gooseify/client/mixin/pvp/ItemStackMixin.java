package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemStack.class)
public class ItemStackMixin {
    @ModifyReturnValue(method = "hasEnchantmentGlint", at = @At("RETURN"))
    private boolean gooseify$glint(boolean shines) {
        return shines && !PvpMods.GLINT.hidden();
    }
}
