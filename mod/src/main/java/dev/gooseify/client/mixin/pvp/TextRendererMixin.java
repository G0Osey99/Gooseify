package dev.gooseify.client.mixin.pvp;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.gooseify.client.util.Names;
import net.minecraft.client.render.TextRenderer;
import org.spongepowered.asm.mixin.Mixin;

import java.util.List;

/** Names are changed as they're written, and measured the same way so everything still lines up. */
@Mixin(TextRenderer.class)
public class TextRendererMixin {
    @WrapMethod(method = "draw(Ljava/lang/String;FFIZ)I")
    private int gooseify$draw(String text, float x, float y, int argb, boolean shadow, Operation<Integer> original) {
        return original.call(Names.shown(text), x, y, argb, shadow);
    }

    @WrapMethod(method = "getWidth(Ljava/lang/String;)I")
    private int gooseify$width(String text, Operation<Integer> original) {
        return original.call(Names.shown(text));
    }

    @WrapMethod(method = "split")
    private List<String> gooseify$split(String text, int width, Operation<List<String>> original) {
        return original.call(Names.shown(text), width);
    }
}
