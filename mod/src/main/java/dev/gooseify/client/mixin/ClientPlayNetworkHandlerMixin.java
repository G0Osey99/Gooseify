package dev.gooseify.client.mixin;

import dev.gooseify.client.hypixel.ChatTagger;
import dev.gooseify.client.hypixel.HypixelMods;
import dev.gooseify.client.hypixel.StatsEngine;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.replay.Playback;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.ChatMessageS2CPacket;
import net.minecraft.network.packet.s2c.play.TitlesS2CPacket;
import net.minecraft.text.Formatting;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public class ClientPlayNetworkHandlerMixin {
    /** Chat lines only: type 2 is the text above the hotbar. */
    @Inject(method = "handleChatMessage", cancellable = true, at = @At(value = "INVOKE", target = "Lnet/minecraft/network/packet/s2c/play/ChatMessageS2CPacket;getType()B"))
    private void gooseify$chat(ChatMessageS2CPacket packet, CallbackInfo ci) {
        if (Playback.on()) return;
        if (packet.getType() == 2) {
            HypixelMods.HEIGHT_LIMIT.heard(Formatting.strip(packet.getMessage().getFormattedString()));
            return;
        }
        String formatted = packet.getMessage().getFormattedString();
        boolean hide = StatsEngine.chat(formatted);
        if (Modules.chat(formatted, Formatting.strip(formatted)) || hide) ci.cancel();
    }

    @ModifyArg(method = "handleChatMessage", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/chat/ChatGui;addMessage(Lnet/minecraft/text/Text;)V"))
    private Text gooseify$tag(Text line) {
        return Playback.on() ? line : ChatTagger.tag(line);
    }

    /** Not reached for the packet that clears the title. */
    @Inject(method = "handleTitles", at = @At("TAIL"))
    private void gooseify$title(TitlesS2CPacket packet, CallbackInfo ci) {
        if (packet.getText() == null || Playback.on()) return;
        String text = packet.getText().getFormattedString();
        if (packet.getType() == TitlesS2CPacket.Type.TITLE) StatsEngine.title(text, "");
        else if (packet.getType() == TitlesS2CPacket.Type.SUBTITLE) StatsEngine.title("", text);
    }
}
