package dev.gooseify.client.mixin;

import dev.gooseify.client.ui.CleanMenus;
import net.minecraft.client.gui.screen.ProgressScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.DownloadingTerrainScreen;
import net.minecraft.client.resource.language.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The screens between the menu and a world. They do real work, so they stay Minecraft's and only look like ours. */
@Mixin({ConnectScreen.class, DownloadingTerrainScreen.class, ProgressScreen.class})
public abstract class WaitingScreensMixin extends Screen {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void gooseify$waiting(int mouseX, int mouseY, float tickDelta, CallbackInfo ci) {
        if (!CleanMenus.on()) return;
        String title;
        int progress = -1;
        if (this instanceof ProgressScreenAccessor screen) {
            // Minecraft closes it while drawing it.
            if (screen.gooseify$done()) return;
            title = screen.gooseify$title().isEmpty() ? I18n.translate("menu.loadingLevel") : screen.gooseify$title();
            if (screen.gooseify$progress() > 0) progress = screen.gooseify$progress();
        } else if (this instanceof ConnectScreenAccessor screen) {
            title = I18n.translate(screen.gooseify$connection() == null ? "connect.connecting" : "connect.authorizing");
        } else {
            title = I18n.translate("multiplayer.downloadingTerrain");
        }
        CleanMenus.waiting(title, "", progress);
        super.render(mouseX, mouseY, tickDelta);
        ci.cancel();
    }
}
