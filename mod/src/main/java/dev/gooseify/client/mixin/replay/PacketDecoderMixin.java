package dev.gooseify.client.mixin.replay;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.replay.Recorder;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.PacketDecoder;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.PacketFlow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PacketDecoder.class)
public class PacketDecoderMixin {
    @Shadow
    @Final
    private PacketFlow flow;

    /** The bytes themselves: a packet that has been read can't always be written again. */
    @WrapOperation(method = "decode", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/packet/Packet;read(Lnet/minecraft/network/PacketByteBuf;)V"))
    private void gooseify$record(Packet<?> packet, PacketByteBuf from, Operation<Void> read) {
        int start = from.readerIndex();
        read.call(packet, from);
        if (flow == PacketFlow.CLIENTBOUND) Recorder.received(packet, from.slice(start, from.readerIndex() - start));
    }
}
