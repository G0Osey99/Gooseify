package dev.gooseify.client.mixin.replay;

import dev.gooseify.client.replay.Recorder;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.LoginS2CPacket;
import net.minecraft.network.packet.s2c.play.PlayerRespawnS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public class ClientPlayNetworkHandlerMixin {
    @Inject(method = "handleLogin", at = @At("TAIL"))
    private void gooseify$joined(LoginS2CPacket packet, CallbackInfo ci) {
        Recorder.worldMade(packet);
    }

    @Inject(method = "handlePlayerRespawn", at = @At("TAIL"))
    private void gooseify$moved(PlayerRespawnS2CPacket packet, CallbackInfo ci) {
        Recorder.worldMade(packet);
    }
}
