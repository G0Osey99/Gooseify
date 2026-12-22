package dev.gooseify.client.mixin.hud;

import net.minecraft.client.resource.pack.ResourcePacks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.awt.image.BufferedImage;

@Mixin(ResourcePacks.UnopenedPack.class)
public interface UnopenedPackAccessor {
    @Accessor("icon")
    BufferedImage gooseify$icon();
}
