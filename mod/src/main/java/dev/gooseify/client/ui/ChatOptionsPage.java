package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import net.minecraft.client.options.GameOptions.Option;
import net.minecraft.entity.living.player.PlayerEntity.ChatVisibility;

import java.util.Arrays;
import java.util.List;

final class ChatOptionsPage extends OptionPage {
    ChatOptionsPage() {
        super("Chat", "options.chat.title", Icons.MESSAGE_SQUARE);
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        ui.c.text(title(), x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        float top = y + 48, view = h - 48 + Menu.MARGIN, at = top;
        ui.beginScroll("chat", x, top, w + 14, view);
        String[] shown = Arrays.stream(ChatVisibility.values()).map(each -> Words.of(each.getId())).toArray(String[]::new);
        int now = options.chatVisibility.getIndex();
        at += Card.draw(ui, List.of(
                Card.choice(ui, "visibility", Words.of("options.chat.visibility"), "", shown, now, i -> options.set(Option.CHAT_VISIBILITY, i - now + shown.length)),
                toggle(ui, Option.CHAT_COLOR, ""),
                toggle(ui, Option.CHAT_LINKS, ""),
                toggle(ui, Option.CHAT_LINKS_PROMPT, "").when(options.chatLinks)), x, at, w) + 14;
        at += Card.draw(ui, List.of(
                slider(ui, Option.CHAT_OPACITY, "", 100),
                slider(ui, Option.CHAT_SCALE, "", 100),
                slider(ui, Option.CHAT_WIDTH, "", 56),
                slider(ui, Option.CHAT_HEIGHT_FOCUSED, "", 32),
                slider(ui, Option.CHAT_HEIGHT_UNFOCUSED, "", 32)), x, at, w) + 14;
        at += Card.draw(ui, List.of(toggle(ui, Option.REDUCED_DEBUG_INFO, "Hides where you are from F3")), x, at, w);
        ui.endScroll("chat", x, top, w + 14, view, at - top + 8);
    }
}
