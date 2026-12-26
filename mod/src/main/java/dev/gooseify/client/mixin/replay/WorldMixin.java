package dev.gooseify.client.mixin.replay;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.replay.Playback;
import dev.gooseify.client.replay.Recorder;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(World.class)
public class WorldMixin {
    /** So a replay can go back to before it, and so a recording has what the player did when they did it. */
    @WrapOperation(method = "setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/state/BlockState;I)Z", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/chunk/WorldChunk;setBlockState(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/state/BlockState;)Lnet/minecraft/block/state/BlockState;"))
    private BlockState gooseify$changed(WorldChunk chunk, BlockPos pos, BlockState state, Operation<BlockState> set) {
        if (!Playback.on()) {
            BlockState was = set.call(chunk, pos, state);
            if (was != null && (Object) this instanceof ClientWorld world) Recorder.changed(world, pos);
            return was;
        }
        BlockEntity entity = chunk.getBlockEntities().get(pos);
        BlockState was = set.call(chunk, pos, state);
        if (was != null) Playback.changed(pos, was, entity);
        return was;
    }
}
