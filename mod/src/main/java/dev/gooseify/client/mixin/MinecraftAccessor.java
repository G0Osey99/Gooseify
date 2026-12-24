package dev.gooseify.client.mixin;

import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Session;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
public interface MinecraftAccessor {
    @Mutable
    @Accessor("session")
    void gooseify$session(Session session);

    /** Empty until Minecraft first needs them. */
    @Accessor("profileProperties")
    PropertyMap gooseify$profileProperties();
}
