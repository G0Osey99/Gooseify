package dev.gooseify.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.ui.CleanMenus;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** The knob, which vanilla draws in two halves over the button. The names need their owners to survive remapping. */
@Mixin(targets = {
        "net.minecraft.client.gui.widget.OptionSliderWidget",
        "net.minecraft.client.gui.screen.menu.world.GeneratorOptionSlider",
        "net.minecraft.client.gui.screen.menu.options.SoundsScreen$SoundSliderWidget",
})
public class SliderMixin {
    @WrapOperation(method = "renderBackground", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/widget/OptionSliderWidget;drawTexture(IIIIII)V", ordinal = 0),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screen/menu/world/GeneratorOptionSlider;drawTexture(IIIIII)V", ordinal = 0),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screen/menu/options/SoundsScreen$SoundSliderWidget;drawTexture(IIIIII)V", ordinal = 0)
    })
    private void gooseify$knob(@Coerce ButtonWidget self, int x, int y, int u, int v, int w, int h, Operation<Void> original) {
        if (CleanMenus.on()) CleanMenus.slider(self.x, self.y, h, x);
        else original.call(self, x, y, u, v, w, h);
    }

    @WrapOperation(method = "renderBackground", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/widget/OptionSliderWidget;drawTexture(IIIIII)V", ordinal = 1),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screen/menu/world/GeneratorOptionSlider;drawTexture(IIIIII)V", ordinal = 1),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screen/menu/options/SoundsScreen$SoundSliderWidget;drawTexture(IIIIII)V", ordinal = 1)
    })
    private void gooseify$noSecondHalf(@Coerce ButtonWidget self, int x, int y, int u, int v, int w, int h, Operation<Void> original) {
        if (!CleanMenus.on()) original.call(self, x, y, u, v, w, h);
    }
}
