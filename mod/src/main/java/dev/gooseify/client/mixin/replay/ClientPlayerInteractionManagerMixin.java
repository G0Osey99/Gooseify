package dev.gooseify.client.mixin.replay;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.replay.Recorder;
import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.BlockMiningProgressS2CPacket;
import net.minecraft.network.packet.s2c.play.WorldEventS2CPacket;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientPlayerInteractionManager.class)
public class ClientPlayerInteractionManagerMixin {
    /** The cracks and the crumbs of blocks the player breaks. A server only shows them to everybody else. */
    @WrapOperation(method = {"startMiningBlock", "stopMiningBlock", "tickBlockMining"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/world/ClientWorld;updateBlockMiningProgress(ILnet/minecraft/util/math/BlockPos;I)V"))
    private void gooseify$cracks(ClientWorld world, int id, BlockPos pos, int progress, Operation<Void> update) {
        update.call(world, id, pos, progress);
        if (Recorder.running()) Recorder.own(new BlockMiningProgressS2CPacket(id, pos, progress));
    }

    @WrapOperation(method = "finishMiningBlock", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/World;doEvent(ILnet/minecraft/util/math/BlockPos;I)V"))
    private void gooseify$broken(World world, int event, BlockPos pos, int data, Operation<Void> doEvent) {
        doEvent.call(world, event, pos, data);
        if (Recorder.running()) Recorder.own(new WorldEventS2CPacket(event, pos, data, false));
    }

    // The blocks that change by one of these are the player's own doing.

    @WrapMethod(method = "useBlock")
    private boolean gooseify$useBlock(LocalClientPlayerEntity player, ClientWorld world, ItemStack item, BlockPos pos, Direction face, Vec3d at, Operation<Boolean> use) {
        Recorder.acts(true);
        try {
            return use.call(player, world, item, pos, face, at);
        } finally {
            Recorder.acts(false);
        }
    }

    @WrapMethod(method = "useItem")
    private boolean gooseify$useItem(PlayerEntity player, World world, ItemStack item, Operation<Boolean> use) {
        Recorder.acts(true);
        try {
            return use.call(player, world, item);
        } finally {
            Recorder.acts(false);
        }
    }

    @WrapMethod(method = "finishMiningBlock")
    private boolean gooseify$breakBlock(BlockPos pos, Direction face, Operation<Boolean> finish) {
        Recorder.acts(true);
        try {
            return finish.call(pos, face);
        } finally {
            Recorder.acts(false);
        }
    }

    @WrapMethod(method = "instaMineBlock")
    private static void gooseify$putOut(Minecraft minecraft, ClientPlayerInteractionManager manager, BlockPos pos, Direction face, Operation<Void> mine) {
        Recorder.acts(true);
        try {
            mine.call(minecraft, manager, pos, face);
        } finally {
            Recorder.acts(false);
        }
    }
}
