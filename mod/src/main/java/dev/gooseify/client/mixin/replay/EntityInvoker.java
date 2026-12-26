package dev.gooseify.client.mixin.replay;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Entity.class)
public interface EntityInvoker {
    @Invoker("makesSteps")
    boolean gooseify$makesSteps();

    @Invoker("playStepSound")
    void gooseify$step(BlockPos pos, Block block);
}
