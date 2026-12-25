package dev.gooseify.client.mixin.hud;

import dev.gooseify.client.module.hud.Hits;
import dev.gooseify.client.module.hud.Joined;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.network.packet.s2c.play.EntityEventS2CPacket;
import net.minecraft.network.packet.s2c.play.GameEventS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public class HudPlayNetworkHandlerMixin {
    @Shadow
    private ClientWorld world;

    /** One of these is made for each connection, and kept while a network moves the player between its servers. */
    @Inject(method = "<init>", at = @At("RETURN"))
    private void gooseify$joined(CallbackInfo ci) {
        Joined.now();
    }

    /** Event 2 is "this was hurt". */
    @Inject(method = "handleEntityEvent", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;doEvent(B)V"))
    private void gooseify$hurt(EntityEventS2CPacket packet, CallbackInfo ci) {
        if (packet.getEvent() != 2) return;
        Entity entity = packet.getEntity(world);
        if (entity != null) Hits.hurt(entity);
    }

    /** Game event 6 is "your arrow hit a player". Minecraft only plays a sound for it. */
    @Inject(method = "handleGameEvent", at = @At("TAIL"))
    private void gooseify$arrowLanded(GameEventS2CPacket packet, CallbackInfo ci) {
        if (packet.getEvent() == 6) PvpMods.HIT_MARKER.hit();
    }
}
