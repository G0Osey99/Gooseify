package dev.gooseify.client.mixin.replay;

import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.UUID;

@Mixin(ClientPlayNetworkHandler.class)
public interface ClientPlayNetworkHandlerAccessor {
    @Accessor("world")
    void gooseify$world(ClientWorld world);

    @Accessor("onlinePlayers")
    Map<UUID, PlayerInfo> gooseify$onlinePlayers();
}
