package dev.gooseify.client.hypixel;

import dev.gooseify.client.mixin.ChatGuiAccessor;
import dev.gooseify.core.game.GooseifyCore.ChatTag;
import net.minecraft.client.Minecraft;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

/** Puts a player's ratio in front of what they say, at once if it's known, or as soon as it is. */
public final class ChatTagger {
    private static final long WAIT_MS = 20_000;

    private record Waiting(String name, LiteralText line, long since) {
    }

    private static final List<Waiting> WAITING = new ArrayList<>();

    private ChatTagger() {
    }

    static void clear() {
        WAITING.clear();
    }

    /** The line to show instead of this one. */
    public static Text tag(Text line) {
        if (!StatsEngine.running()) return line;
        Optional<String> sender = StatsEngine.core().chatTagSender(line.getFormattedString());
        if (sender.isEmpty()) return line;
        Optional<ChatTag> known = StatsEngine.core().chatTag(sender.get());
        if (known.isPresent() && !says(known.get())) return line;
        LiteralText whole = new LiteralText("");
        whole.append(known.map(ChatTagger::text).orElseGet(() -> new LiteralText("")));
        whole.append(line);
        if (known.isEmpty()) WAITING.add(new Waiting(sender.get(), whole, System.currentTimeMillis()));
        return whole;
    }

    private static boolean says(ChatTag tag) {
        return !tag.prefix().replaceAll("\u00a7.", "").isBlank();
    }

    private static Text text(ChatTag tag) {
        LiteralText text = new LiteralText(tag.prefix());
        text.getStyle().setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new LiteralText(tag.hover())));
        return text;
    }

    static void tick() {
        if (WAITING.isEmpty() || StatsEngine.core() == null) return;
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (Iterator<Waiting> it = WAITING.iterator(); it.hasNext(); ) {
            Waiting waiting = it.next();
            Optional<ChatTag> tag = StatsEngine.core().chatTag(waiting.name);
            if (tag.isPresent() && says(tag.get())) {
                waiting.line.getSiblings().set(0, text(tag.get()));
                changed = true;
            }
            if (tag.isPresent() || now - waiting.since > WAIT_MS) it.remove();
        }
        if (!changed) return;
        // The game keeps each line cut to the chat's width; have it cut them again, without losing your place.
        var chat = Minecraft.getInstance().gui.getChat();
        int scroll = ((ChatGuiAccessor) chat).gooseify$scroll();
        chat.reset();
        chat.scroll(scroll);
    }
}
