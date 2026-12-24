package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.pvp.PvpMods;
import net.minecraft.client.options.GameOptions.Option;
import net.minecraft.entity.living.player.PlayerEntity.ChatVisibility;

import java.util.Arrays;
import java.util.List;

final class ChatOptionsPage extends OptionPage {
    private final OptionsWindow window;

    ChatOptionsPage(OptionsWindow window) {
        super("Chat", "options.chat.title", Icons.MESSAGE_SQUARE);
        this.window = window;
    }

    @Override
    protected List<Card.Group> groups(Ui ui) {
        String[] shown = Arrays.stream(ChatVisibility.values()).map(each -> Words.of(each.getId())).toArray(String[]::new);
        int now = options.chatVisibility.getIndex();
        return List.of(
                new Card.Group("Messages",
                        Card.choice(ui, "visibility", Words.of("options.chat.visibility"), "", shown, now, i -> options.set(Option.CHAT_VISIBILITY, i - now + shown.length)),
                        toggle(ui, Option.CHAT_COLOR, ""),
                        toggle(ui, Option.CHAT_LINKS, ""),
                        toggle(ui, Option.CHAT_LINKS_PROMPT, "").when(options.chatLinks)),
                new Card.Group("Size and look",
                        slider(ui, Option.CHAT_OPACITY, "", 100),
                        slider(ui, Option.CHAT_SCALE, "", 100),
                        slider(ui, Option.CHAT_WIDTH, "", 56),
                        slider(ui, Option.CHAT_HEIGHT_FOCUSED, "", 32),
                        slider(ui, Option.CHAT_HEIGHT_UNFOCUSED, "", 32)),
                new Card.Group("More", Card.link(ui, "chat-mod", "The " + PvpMods.CHAT.name + " mod", PvpMods.CHAT.about, () -> window.leave(() -> Menu.openAt(PvpMods.CHAT, window)))));
    }
}
