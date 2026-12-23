package dev.gooseify.client.mixin;

import net.minecraft.client.gui.screen.menu.multiplayer.ConnectScreen;
import net.minecraft.network.Connection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ConnectScreen.class)
public interface ConnectScreenAccessor {
    @Accessor("connection")
    Connection gooseify$connection();
}
