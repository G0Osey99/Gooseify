package dev.gooseify.client.mixin.pvp;

import net.minecraft.client.render.model.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ModelPart.class)
public interface ModelPartAccessor {
    @Accessor("compiled")
    boolean gooseify$compiled();

    @Accessor("glList")
    int gooseify$list();
}
