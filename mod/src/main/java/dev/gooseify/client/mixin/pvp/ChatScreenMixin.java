package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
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
    @Inject(method = "init", at = @At("TAIL"))
    private void gooseify$opened(CallbackInfo ci) {
        PvpMods.CHAT_TABS.opened((ChatScreen) (Object) this);
    }

    @Inject(method = "removed", at = @At("TAIL"))
    private void gooseify$closed(CallbackInfo ci) {
        PvpMods.CHAT_TABS.closed();
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void gooseify$tabs(int mouseX, int mouseY, float tickDelta, CallbackInfo ci) {
        PvpMods.CHAT_TABS.draw(((ChatScreen) (Object) this).height);
    }

    /** The arrow keys bring back what was typed, not the command that went in front of it. */
    @WrapOperation(method = "keyPressed", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screen/game/ChatScreen;sendChatMessage(Ljava/lang/String;)V"))
    private void gooseify$send(ChatScreen screen, String typed, Operation<Void> original) {
        String said = PvpMods.CHAT_TABS.said(typed);
        if (said.equals(typed)) {
            original.call(screen, typed);
            return;
        }
        Minecraft.getInstance().gui.getChat().addRecentMessage(typed);
        screen.sendChatMessage(said, false);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void gooseify$copy(int mouseX, int mouseY, int button, CallbackInfo ci) {
        if (button != 0) return;
        if (PvpMods.CHAT_TABS.clicked()) {
            ci.cancel();
            return;
        }
        if (!PvpMods.CHAT.active()) return;
        ChatLines chat = (ChatLines) Minecraft.getInstance().gui.getChat();
        if (PvpMods.CHAT.clicked(chat.gooseify$lineAt(Mouse.getX(), Mouse.getY()))) ci.cancel();
    }
}
