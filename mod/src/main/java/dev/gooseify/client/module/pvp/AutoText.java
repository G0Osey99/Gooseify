package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Messages;

/** One press sends one message. Nothing repeats, waits or is sent by itself. */
public final class AutoText extends Module {
    private final Messages messages = add(new Messages("messages", "Messages").about("Press its key in the game to send one"));

    public AutoText() {
        super("auto-text", "Auto text", "Sends a message with one key", Icons.ZAP, Category.UTILITY, false);
        keywords("autotext hotkey bind keybind macro chat command quick message");
        blockedOnHypixel("Hypixel counts this as a macro");
    }

    @Override
    public void keyPressed(int code) {
        // Minecraft lets keys through some of its screens, such as the inventory.
        String text = mc.screen == null && mc.player != null ? messages.sentBy(code) : null;
        if (text != null) mc.player.sendChat(text);
    }
}
