package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.Screenshot;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.awt.image.RenderedImage;
import java.io.File;
import java.io.IOException;

@Mixin(Screenshot.class)
public class ScreenshotMixin {
    private static final String TAKE = "Lnet/minecraft/client/Screenshot;take(Ljava/io/File;Ljava/lang/String;IILnet/minecraft/client/render/pipeline/RenderTarget;)Lnet/minecraft/text/Text;";

    @WrapOperation(method = TAKE, at = @At(value = "INVOKE", remap = false,
            target = "Ljavax/imageio/ImageIO;write(Ljava/awt/image/RenderedImage;Ljava/lang/String;Ljava/io/File;)Z"))
    private static boolean gooseify$save(RenderedImage picture, String format, File file, Operation<Boolean> original) throws IOException {
        return PvpMods.SCREENSHOTS.save(picture, file) || original.call(picture, format, file);
    }

    @ModifyReturnValue(method = TAKE, at = @At("RETURN"))
    private static Text gooseify$line(Text line) {
        return PvpMods.SCREENSHOTS.line(line);
    }
}
