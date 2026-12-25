package dev.gooseify.client.mixin.replay;

import dev.gooseify.client.replay.Playback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.network.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientPlayerEntity.class)
public class ClientPlayerEntityMixin {
    /** In a replay the player is the camera. Like a spectator, that can be inside a wall and see out of it. */
    @Inject(method = "isSpectator", at = @At("HEAD"), cancellable = true)
    private void gooseify$camera(CallbackInfoReturnable<Boolean> cir) {
        if (gooseify$isCamera()) cir.setReturnValue(!Playback.throughEyes());
    }

    /** The hand has the skin of whoever is being looked through. */
    @Inject(method = "getInfo", at = @At("HEAD"), cancellable = true)
    private void gooseify$hand(CallbackInfoReturnable<PlayerInfo> cir) {
        if (gooseify$isCamera()) cir.setReturnValue(Playback.hand());
    }

    private boolean gooseify$isCamera() {
        return Playback.on() && (Object) this == Minecraft.getInstance().player;
    }
}
