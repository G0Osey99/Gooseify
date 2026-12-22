package dev.gooseify.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.gooseify.client.hypixel.StatsEngine;
import net.minecraft.client.gui.overlay.PlayerTabOverlay;
import net.minecraft.client.network.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerTabOverlay.class)
public class PlayerTabOverlayMixin {
    @ModifyReturnValue(method = "getDisplayName", at = @At("RETURN"))
    private String gooseify$stats(String shown, PlayerInfo player) {
        return StatsEngine.tabName(player.getProfile().getName(), shown);
    }
}
