package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.text.Text;
import org.lwjgl.input.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(Screen.class)
public class ScreenMixin {
    @Shadow
    public int height;

    @WrapMethod(method = "renderTooltip(Ljava/util/List;II)V")
    private void gooseify$tooltip(List<String> text, int mouseX, int mouseY, Operation<Void> original) {
        int offset = text.isEmpty() ? 0 : PvpMods.TOOLTIPS.offset(text, mouseY, height);
        if (offset == 0) {
            original.call(text, mouseX, mouseY);
            return;
        }
        GlStateManager.pushMatrix();
        GlStateManager.translatef(0, offset, 0);
        original.call(text, mouseX, mouseY);
        GlStateManager.popMatrix();
    }

    @Inject(method = "handleClickEvent", at = @At("HEAD"), cancellable = true)
    private void gooseify$clicked(Text text, CallbackInfoReturnable<Boolean> cir) {
        if (text != null && PvpMods.SCREENSHOTS.clicked(text.getStyle().getClickEvent())) cir.setReturnValue(true);
    }

    @Inject(method = "handleMouse", at = @At("HEAD"))
    private void gooseify$wheel(CallbackInfo ci) {
        PvpMods.TOOLTIPS.scrolled(Mouse.getEventDWheel());
    }
}
