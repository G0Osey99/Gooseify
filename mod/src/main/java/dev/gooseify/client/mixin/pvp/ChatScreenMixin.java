package dev.gooseify.client.mixin.pvp;

import dev.gooseify.client.module.pvp.ChatLines;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.game.ChatScreen;
import org.lwjgl.input.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatScreen.class)
public class ChatScreenMixin {
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void gooseify$copy(int mouseX, int mouseY, int button, CallbackInfo ci) {
        if (button != 0 || !PvpMods.CHAT.active()) return;
        ChatLines chat = (ChatLines) Minecraft.getInstance().gui.getChat();
        if (PvpMods.CHAT.clicked(chat.gooseify$lineAt(Mouse.getX(), Mouse.getY()))) ci.cancel();
    }
}
