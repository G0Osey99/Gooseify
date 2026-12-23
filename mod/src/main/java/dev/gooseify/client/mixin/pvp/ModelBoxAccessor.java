package dev.gooseify.client.mixin.pvp;

import net.minecraft.client.render.model.Box;
import net.minecraft.client.render.model.Polygon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Box.class)
public interface ModelBoxAccessor {
    @Accessor("faces")
    void gooseify$setFaces(Polygon[] faces);
}
