package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.mixin.pvp.ChatScreenAccessor;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.Pointer;
import dev.gooseify.client.util.Server;
import dev.gooseify.core.parse.ChatTab;
import net.minecraft.client.gui.screen.game.ChatScreen;
import net.minecraft.client.render.Window;
import net.minecraft.text.Formatting;
import net.minecraft.text.Text;

import java.util.EnumSet;
import java.util.Set;

/**
 * Tabs between the open chat and the line you type in. They only choose what the open chat shows: closed, it shows
 * everything, since nothing on the screen then says that a part is missing.
 */
public final class ChatTabs extends Module {
    /** The most a server takes in one message, the command in front included. */
    private static final int LONGEST = 100;
    /** Minecraft leaves 14 of its own pixels between the chat and the line under it. */
    private static final int LEFT = 2, BOTTOM = 27, TALL = 12;
    private static final float HEIGHT = 22, PAD = 10, GAP = 2, SIZE = 13;
    /** Minecraft's own number for the names it lists when you press Tab. */
    private static final int COMPLETIONS = 1;

    private final Toggle send = toggle("send", "Talk to the open tab", true).about("What you type goes to your party, your guild or whoever last wrote to you");

    private final Set<ChatTab> unread = EnumSet.noneOf(ChatTab.class);
    private final float[] ends = new float[ChatTab.values().length];
    private ChatTab tab = ChatTab.ALL;
    private ChatScreen open;
    /** The chat was laid out with only a part of it. */
    private boolean partly;
    /** Where the tabs were drawn, in pixels from the top left. */
    private float left, top, bottom;

    public ChatTabs() {
        super("chat-tabs", "Chat tabs", "Party, guild and messages apart", Icons.LAYERS, Category.UTILITY, false);
        keywords("hypixel channel private message pm dm whisper filter");
    }

    /** Whether they're on the screen now. */
    public boolean shown() {
        return open != null && active() && Server.onHypixel();
    }

    // --- The chat's screen ---

    /** Also when the window changes size. */
    public void opened(ChatScreen screen) {
        open = screen;
        if (!shown()) return;
        limit();
        if (tab != ChatTab.ALL) lay();
    }

    /** Whatever happened meanwhile, such as being disconnected: the rest comes back. */
    public void closed() {
        open = null;
        unread.clear();
        if (partly) lay();
    }

    private void lay() {
        partly = open != null && tab != ChatTab.ALL;
        mc.gui.getChat().reset();
    }

    private void limit() {
        ((ChatScreenAccessor) open).gooseify$field().setMaxLength(LONGEST - (send.on() ? tab.command.length() : 0));
    }

    /** True if the click was on a tab. */
    public boolean clicked() {
        if (!shown()) return false;
        ChatTab under = under();
        if (under == null) return false;
        if (under != tab) {
            tab = under;
            unread.remove(tab);
            limit();
            lay();
        }
        return true;
    }

    private ChatTab under() {
        float x = Pointer.x(), y = Pointer.y(mc.height);
        if (x < left || y < top || y >= bottom) return null;
        for (ChatTab each : ChatTab.values()) if (x < ends[each.ordinal()]) return each;
        return null;
    }

    /** What to send for what was typed. */
    public String said(String typed) {
        return shown() && send.on() && !typed.startsWith("/") ? tab.command + typed : typed;
    }

    // --- Messages ---

    /** Whether the open tab has this message. relaid: it isn't new, but being laid out again. */
    public boolean has(Text message, int id, boolean relaid) {
        if (!shown() || id == COMPLETIONS || tab == ChatTab.ALL && relaid) return true;
        String plain = Formatting.strip(message.getFormattedString());
        // "All" has every line, so while it's open nothing is missed.
        if (!relaid && tab != ChatTab.ALL) for (ChatTab each : ChatTab.values()) if (each != ChatTab.ALL && each != tab && each.has(plain)) unread.add(each);
        return tab.has(plain);
    }

    // --- Drawing ---

    public void draw(int screenHeight) {
        if (!shown()) return;
        int gui = new Window(mc).getScale();
        float scale = TALL * gui / HEIGHT;
        left = LEFT * gui;
        top = (screenHeight - BOTTOM) * gui;
        bottom = top + TALL * gui;
        Canvas c = Canvas.get();
        c.begin();
        c.push(left, top, scale, 1);
        ChatTab under = under();
        float x = 0;
        for (ChatTab each : ChatTab.values()) {
            boolean on = each == tab;
            float w = c.width(each.label, SIZE, Weight.MEDIUM) + PAD * 2;
            c.rect(x, 0, w, HEIGHT, on ? Theme.HUD_PANEL : 0x80000000);
            c.text(each.label, x + PAD, HEIGHT / 2, SIZE, on ? Theme.TEXT : each == under ? Theme.TEXT : Theme.SOFT);
            if (on) c.rect(x, HEIGHT - 2, w, 2, Theme.accent());
            if (unread.contains(each)) c.circle(x + w - 5, 6, 2.5f, Theme.accent());
            x += w + GAP;
            ends[each.ordinal()] = left + x * scale;
        }
        c.pop();
        c.end();
    }
}
