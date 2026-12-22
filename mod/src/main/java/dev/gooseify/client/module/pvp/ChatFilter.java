package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Text;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.core.parse.ChatKind;

import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/** Leaves out kinds of chat lines. The stats still read them. */
public final class ChatFilter extends Module {
    private final Map<ChatKind, Toggle> kinds = new EnumMap<>(ChatKind.class);
    private final Text words;
    private String readFrom = "";
    private List<String> hidden = List.of();

    public ChatFilter() {
        super("chat-filter", "Chat filter", "Leaves out lines you don't need", Icons.LIST_CHECKS, Category.UTILITY, false);
        keywords("hide join leave party private message watchdog spam block word");
        kind(ChatKind.LOBBY_JOIN, "Players joining a lobby", true, "On Hypixel");
        kind(ChatKind.ANNOUNCEMENT, "Watchdog announcements", true, "On Hypixel");
        kind(ChatKind.FIND, "Mystery box finds", true, "On Hypixel");
        kind(ChatKind.FRIEND_STATUS, "Friends joining and leaving", false, "On Hypixel");
        kind(ChatKind.GUILD_STATUS, "Guild members joining and leaving", false, "On Hypixel");
        kind(ChatKind.PARTY, "Party chat", false, "Conversations");
        kind(ChatKind.GUILD, "Guild chat", false, "Conversations");
        kind(ChatKind.PRIVATE, "Private messages", false, "Conversations");
        words = text("words", "Lines with these words", "", 200).placeholder("free ranks, sub to").group("Your own").about("Put a comma between them");
    }

    private void kind(ChatKind kind, String name, boolean on, String group) {
        kinds.put(kind, toggle(kind.name().toLowerCase(Locale.ROOT).replace('_', '-'), name, on).group(group));
    }

    @Override
    public boolean chat(String formatted, String plain) {
        ChatKind kind = ChatKind.of(plain);
        if (kind != ChatKind.OTHER && kinds.get(kind).on()) return true;
        if (!readFrom.equals(words.get())) {
            readFrom = words.get();
            hidden = Stream.of(readFrom.toLowerCase(Locale.ROOT).split(",")).map(String::strip).filter(w -> !w.isEmpty()).toList();
        }
        if (hidden.isEmpty()) return false;
        String lower = plain.toLowerCase(Locale.ROOT);
        return hidden.stream().anyMatch(lower::contains);
    }
}
