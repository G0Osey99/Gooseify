package dev.gooseify.client.mixin.replay;

import net.minecraft.client.network.PlayerInfo;
import net.minecraft.world.WorldSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PlayerInfo.class)
public interface PlayerInfoInvoker {
    @Invoker("setGameMode")
    void gooseify$gameMode(WorldSettings.GameMode mode);

    @Invoker("setPing")
    void gooseify$ping(int ping);
}
