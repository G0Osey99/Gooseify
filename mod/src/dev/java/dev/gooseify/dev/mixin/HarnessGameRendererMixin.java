package dev.gooseify.dev.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.gooseify.dev.Harness;
import net.minecraft.client.render.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A window opened by a script is often behind another one, where the game would pause and ignore the mouse. */
@Mixin(GameRenderer.class)
public class HarnessGameRendererMixin {
    @ModifyExpressionValue(method = "render(FJ)V", at = @At(value = "INVOKE", target = "Lorg/lwjgl/opengl/Display;isActive()Z"))
    private boolean dev$active(boolean active) {
        return active || Harness.running();
    }
}
