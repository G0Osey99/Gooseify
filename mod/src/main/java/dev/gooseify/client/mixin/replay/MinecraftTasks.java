package dev.gooseify.client.mixin.replay;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Queue;
import java.util.concurrent.FutureTask;

@Mixin(Minecraft.class)
public interface MinecraftTasks {
    /** What other threads left for the next frame, packets among it. Locked on itself. */
    @Accessor("tasks")
    Queue<FutureTask<?>> gooseify$tasks();
}
