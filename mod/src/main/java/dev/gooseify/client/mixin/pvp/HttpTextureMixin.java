package dev.gooseify.client.mixin.pvp;

import dev.gooseify.client.module.pvp.SkinLayers;
import net.minecraft.client.render.texture.HttpTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.awt.image.BufferedImage;

@Mixin(HttpTexture.class)
public class HttpTextureMixin implements SkinLayers.Holder {
    @Unique
    private volatile SkinLayers.Skin gooseify$skin;

    /** The picture arrived, usually on the thread that downloaded it. */
    @Inject(method = "setImage", at = @At("HEAD"))
    private void gooseify$readSkin(BufferedImage image, CallbackInfo ci) {
        gooseify$skin = SkinLayers.Skin.of(image);
    }

    @Override
    public SkinLayers.Skin gooseify$skin() {
        return gooseify$skin;
    }
}
