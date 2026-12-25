package dev.gooseify.client.mixin.replay;

import dev.gooseify.client.replay.Playback;
import dev.gooseify.client.replay.Recorder;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.network.packet.s2c.play.SoundEventS2CPacket;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalClientPlayerEntity.class)
public abstract class LocalClientPlayerEntityMixin extends Entity {
    private LocalClientPlayerEntityMixin(World world) {
        super(world);
    }

    /** The camera of a replay doesn't walk, fall or tell a server where it is. */
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void gooseify$camera(CallbackInfo ci) {
        if (Playback.on()) ci.cancel();
    }

    /** The player's own steps. A server only plays them to everybody else. */
    @Inject(method = "playSound", at = @At("HEAD"))
    private void gooseify$sound(String sound, float volume, float pitch, CallbackInfo ci) {
        if (Recorder.running()) Recorder.own(new SoundEventS2CPacket(sound, x, y, z, volume, pitch));
    }
}
