package dev.gooseify.client.mixin.hud;

import dev.gooseify.client.module.hud.HudMods;
import net.minecraft.client.gui.BossBar;
import net.minecraft.client.gui.GameGui;
import net.minecraft.client.render.Window;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Leaves out what our HUDs draw instead. */
@Mixin(GameGui.class)
public class HudGameGuiMixin {
    @Inject(method = "renderScoreboardObjective", at = @At("HEAD"), cancellable = true)
    private void gooseify$scoreboard(ScoreboardObjective objective, Window window, CallbackInfo ci) {
        if (HudMods.SCOREBOARD.active()) ci.cancel();
    }

    @Inject(method = "renderBossBars", at = @At("HEAD"), cancellable = true)
    private void gooseify$bossBar(CallbackInfo ci) {
        if (!HudMods.BOSS_BAR.active()) return;
        // Vanilla counts down here, a frame at a time, until the bar goes away.
        if (BossBar.name != null && BossBar.timer > 0) BossBar.timer--;
        ci.cancel();
    }
}
