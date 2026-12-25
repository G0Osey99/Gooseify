package dev.gooseify.client.mixin;

import net.minecraft.client.gui.chat.ChatGui;
import net.minecraft.client.gui.ChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(ChatGui.class)
public interface ChatGuiAccessor {
    @Accessor("scroll")
    int gooseify$scroll();

    @Accessor("messages")
    List<ChatMessage> gooseify$messages();

    /** The same ones, cut into lines. */
    @Accessor("trimmedMessages")
    List<ChatMessage> gooseify$lines();
}
