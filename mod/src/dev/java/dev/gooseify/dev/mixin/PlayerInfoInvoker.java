package dev.gooseify.dev.mixin;

import net.minecraft.client.network.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PlayerInfo.class)
public interface PlayerInfoInvoker {
    @Invoker("setPing")
    void dev$setPing(int ping);
}
