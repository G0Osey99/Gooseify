package dev.gooseify.client.mixin.replay;

import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(World.class)
public interface WorldInvoker {
    @Invoker("isChunkLoadedAt")
    boolean gooseify$isLoaded(int x, int z, boolean evenIfEmpty);

    @Accessor("scoreboard")
    void gooseify$scoreboard(Scoreboard scoreboard);
}
