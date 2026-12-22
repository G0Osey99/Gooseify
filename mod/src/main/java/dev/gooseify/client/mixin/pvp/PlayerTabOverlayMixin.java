package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.gui.overlay.PlayerTabOverlay;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.text.Text;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Its size is set where it's called from: see {@link GameGuiMixin}. */
@Mixin(PlayerTabOverlay.class)
public class PlayerTabOverlayMixin {
    @ModifyExpressionValue(method = "render", at = @At(value = "FIELD", ordinal = 0, opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/gui/overlay/PlayerTabOverlay;header:Lnet/minecraft/text/Text;"))
    private Text gooseify$header(Text header) {
        return PvpMods.PLAYER_LIST.hidesHeader() ? null : header;
    }

    @ModifyExpressionValue(method = "render", at = @At(value = "FIELD", ordinal = 0, opcode = Opcodes.GETFIELD, target = "Lnet/minecraft/client/gui/overlay/PlayerTabOverlay;footer:Lnet/minecraft/text/Text;"))
    private Text gooseify$footer(Text footer) {
        return PvpMods.PLAYER_LIST.hidesFooter() ? null : footer;
    }

    @Inject(method = "renderPing", at = @At("HEAD"), cancellable = true)
    private void gooseify$ping(int width, int x, int y, PlayerInfo player, CallbackInfo ci) {
        if (PvpMods.PLAYER_LIST.takesPing(x + width - 1, y, player.getPing())) ci.cancel();
    }
}
