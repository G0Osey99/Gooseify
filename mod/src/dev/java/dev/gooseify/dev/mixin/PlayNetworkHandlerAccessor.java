package dev.gooseify.dev.mixin;

import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.UUID;

@Mixin(ClientPlayNetworkHandler.class)
public interface PlayNetworkHandlerAccessor {
    @Accessor("onlinePlayers")
    Map<UUID, PlayerInfo> dev$onlinePlayers();
}
