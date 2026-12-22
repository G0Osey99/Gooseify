package dev.gooseify.client.mixin.hud;

import dev.gooseify.client.hypixel.HypixelMods;
import dev.gooseify.client.module.hud.Hits;
import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientPlayerInteractionManager.class)
public class HudInteractionManagerMixin {
    @Inject(method = "attackEntity", at = @At("HEAD"))
    private void gooseify$attacked(PlayerEntity player, Entity target, CallbackInfo ci) {
        Hits.attacked(target);
    }

    @Inject(method = "useBlock", at = @At("HEAD"))
    private void gooseify$placing(LocalClientPlayerEntity player, ClientWorld world, ItemStack held, BlockPos pos, Direction face, Vec3d at, CallbackInfoReturnable<Boolean> cir) {
        if (held == null || !(held.getItem() instanceof BlockItem)) return;
        boolean inPlace = world.getBlockState(pos).getBlock().canBeReplaced(world, pos);
        HypixelMods.HEIGHT_LIMIT.placing(world, inPlace ? pos : pos.offset(face), ((BlockItem) held.getItem()).getBlock());
    }
}
