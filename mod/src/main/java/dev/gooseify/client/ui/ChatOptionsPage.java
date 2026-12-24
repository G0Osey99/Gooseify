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
                        Card.choice(ui, "visibility", Words.of("options.chat.visibility"), "", shown, now, i -> show(i - now + shown.length)).reset(now != 0, () -> show(shown.length - now)),
                        toggle(ui, Option.CHAT_COLOR, ""),
                        toggle(ui, Option.CHAT_LINKS, ""),
                        toggle(ui, Option.CHAT_LINKS_PROMPT, "").when(options.chatLinks)),
                new Card.Group("Size and look",
                        slider(ui, Option.CHAT_OPACITY, 10, 100, "%", 90),
                        slider(ui, Option.CHAT_SCALE, 0, 100, "%", 100),
                        slider(ui, Option.CHAT_WIDTH, 40, 320, " px", 56),
                        slider(ui, Option.CHAT_HEIGHT_FOCUSED, 20, 180, " px", 32),
                        slider(ui, Option.CHAT_HEIGHT_UNFOCUSED, 20, 180, " px", 32)),
                new Card.Group("More", Card.link(ui, "chat-mod", "The " + PvpMods.CHAT.name + " mod", PvpMods.CHAT.about, () -> window.leave(() -> Menu.openAt(PvpMods.CHAT, window)))));
    }

    /** Minecraft only knows how many further, and starts again after the last. */
    private void show(int further) {
        options.set(Option.CHAT_VISIBILITY, further);
    }
}
