package dev.gooseify.client.module.pvp;

import net.minecraft.client.gui.ChatMessage;

/** What the chat mixin adds to Minecraft's chat. */
public interface ChatLines {
    /** The line under the mouse, in window pixels from the bottom left, or null. */
    ChatMessage gooseify$lineAt(int x, int y);
}
