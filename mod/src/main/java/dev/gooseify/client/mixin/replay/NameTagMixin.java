package dev.gooseify.client.mixin.replay;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.gooseify.client.replay.Playback;
import net.minecraft.client.render.entity.ArmorStandRenderer;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({EntityRenderer.class, LivingEntityRenderer.class, ArmorStandRenderer.class})
public class NameTagMixin {
    @ModifyReturnValue(method = "shouldRenderNameTag*", at = @At("RETURN"))
    private boolean gooseify$names(boolean shown) {
        return shown && !Playback.hidesNames();
    }
}
