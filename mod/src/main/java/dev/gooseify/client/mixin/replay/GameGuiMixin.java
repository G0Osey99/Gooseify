package dev.gooseify.client.mixin.replay;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.replay.Playback;
import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.gui.chat.ChatGui;
import net.minecraft.client.render.Window;
import net.minecraft.client.render.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameGui.class)
public class GameGuiMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void gooseify$hidden(float tickDelta, CallbackInfo ci) {
        if (!Playback.hidesGui()) return;
        Minecraft.getInstance().gameRenderer.setupGuiState();
        ci.cancel();
    }

    /** Above the controls. */
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/chat/ChatGui;render(I)V"))
    private void gooseify$chat(ChatGui chat, int ticks, Operation<Void> render) {
        if (Playback.hidesChat()) return;
        float up = Math.max(0, Playback.covered() / new Window(Minecraft.getInstance()).getScale() - 34);
        GlStateManager.translatef(0, -up, 0);
        render.call(chat, ticks);
        GlStateManager.translatef(0, up, 0);
    }

    /** What anyone had in their hotbar isn't in a replay. */
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/ClientPlayerInteractionManager;hidesGui()Z"))
    private boolean gooseify$hotbar(ClientPlayerInteractionManager manager, Operation<Boolean> hides) {
        return Playback.on() || hides.call(manager);
    }
}
