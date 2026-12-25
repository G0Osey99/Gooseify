package dev.gooseify.client.mixin;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.config.Config;
import dev.gooseify.client.hud.Hud;
import dev.gooseify.client.hypixel.StatsEngine;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.module.pvp.PvpMods;
import dev.gooseify.client.replay.Filming;
import dev.gooseify.client.replay.Playback;
import dev.gooseify.client.replay.Recorder;
import dev.gooseify.client.ui.HomeScreen;
import dev.gooseify.client.ui.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    @Inject(method = "init", at = @At("TAIL"))
    private void gooseify$ready(CallbackInfo ci) {
        Gooseify.ready();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void gooseify$tick(CallbackInfo ci) {
        Gooseify.tick();
    }

    /** However the game ends, this is the last thing it does. After "stop" it still draws a frame. */
    @Inject(method = "shutdown", at = @At("HEAD"))
    private void gooseify$close(CallbackInfo ci) {
        Config.close();
        PvpMods.SCREENSHOTS.finish();
        StatsEngine.stop();
        Filming.close();
        Playback.save();
        Recorder.close();
    }

    /** Ours in place of the title screen. Vanilla has just checked that's what's opening, and cleared the chat for it. */
    @ModifyVariable(method = "openScreen", argsOnly = true, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/chat/ChatGui;clear()V", shift = At.Shift.AFTER))
    private Screen gooseify$home(Screen screen) {
        return Modules.GENERAL.homeScreen.on() ? new HomeScreen() : screen;
    }

    /** And in place of the pause screen, the options and the others we have our own of. */
    @ModifyVariable(method = "openScreen", argsOnly = true, at = @At("HEAD"))
    private Screen gooseify$ours(Screen screen) {
        return Screens.inPlaceOf(screen);
    }

    /**
     * Above every screen, but still into the game's own render target: Slipstream shows that one, and never what is
     * drawn to the window after it.
     */
    @Inject(method = "runGame", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/ToastGui;render()V", shift = At.Shift.AFTER))
    private void gooseify$notices(CallbackInfo ci) {
        Filming.frame();
        Hud.renderNotices();
    }

    @Inject(method = "setWorld(Lnet/minecraft/client/world/ClientWorld;Ljava/lang/String;)V", at = @At("TAIL"))
    private void gooseify$worldChanged(ClientWorld world, String message, CallbackInfo ci) {
        if (Playback.on()) {
            // Not by us: the game does this when it has run out of memory.
            if (world == null) Playback.close();
            return;
        }
        Modules.worldChanged();
        StatsEngine.worldChanged();
        if (world == null) Recorder.left();
    }
}
