package dev.gooseify.dev.mixin;

import net.minecraft.client.network.PlayerInfo;
import net.minecraft.resource.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PlayerInfo.class)
public interface PlayerInfoInvoker {
    @Invoker("setPing")
    void dev$setPing(int ping);

    @Accessor("skinTexture")
    void dev$setSkin(Identifier skin);

    @Accessor("modelType")
    void dev$setModel(String model);
}
