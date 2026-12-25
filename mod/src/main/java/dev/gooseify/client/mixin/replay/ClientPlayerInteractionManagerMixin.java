package dev.gooseify.client.mixin.replay;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.replay.Recorder;
import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.packet.s2c.play.BlockMiningProgressS2CPacket;
import net.minecraft.network.packet.s2c.play.WorldEventS2CPacket;
import net.minecraft.util.math.BlockPos;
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
}
