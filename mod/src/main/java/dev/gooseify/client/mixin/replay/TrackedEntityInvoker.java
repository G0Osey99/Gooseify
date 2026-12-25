package dev.gooseify.client.mixin.replay;

import net.minecraft.network.packet.Packet;
import net.minecraft.server.TrackedEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(TrackedEntity.class)
public interface TrackedEntityInvoker {
    /** How a server would tell a client that this is here. */
    @Invoker("createAddEntityPacket")
    Packet<?> gooseify$packet();
}
