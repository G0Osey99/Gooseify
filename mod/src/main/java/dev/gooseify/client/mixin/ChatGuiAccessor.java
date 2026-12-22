package dev.gooseify.client.mixin;

import net.minecraft.client.gui.chat.ChatGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ChatGui.class)
public interface ChatGuiAccessor {
    @Accessor("scroll")
    int gooseify$scroll();
}
