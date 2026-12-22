package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.chat.ChatGui;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.game.ChatScreen;
import net.minecraft.entity.living.player.PlayerInventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    @Shadow
    public Screen screen;

    @ModifyVariable(method = "openScreen", at = @At("HEAD"), argsOnly = true)
    private Screen gooseify$opening(Screen next) {
        if (!PvpMods.CHAT.active()) return next;
        String typed = screen instanceof ChatScreen ? ((ChatScreenAccessor) screen).gooseify$field().getText() : null;
        return PvpMods.CHAT.opening(screen, next, typed);
    }

    @WrapWithCondition(method = "openScreen", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/chat/ChatGui;clear()V"))
    private boolean gooseify$clearsChat(ChatGui chat) {
        return !PvpMods.CHAT.keepsHistory();
    }

    @WrapWithCondition(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/living/player/PlayerInventory;scrollInHotbar(I)V"))
    private boolean gooseify$wheel(PlayerInventory inventory, int amount) {
        return !PvpMods.ZOOM.scrolled(amount);
    }

    @ModifyReturnValue(method = "getMaxFramerate", at = @At("RETURN"))
    private int gooseify$maxFps(int fps) {
        return PvpMods.PERFORMANCE.maxFps(fps);
    }
}
