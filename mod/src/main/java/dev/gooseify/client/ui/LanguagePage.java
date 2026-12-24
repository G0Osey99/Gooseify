package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import net.minecraft.client.options.GameOptions.Option;
import net.minecraft.client.resource.language.Language;
import net.minecraft.client.resource.language.LanguageManager;

import java.util.List;
import java.util.Locale;

final class LanguagePage extends OptionPage {
    private static final float ROW = 40;

    private final OptionsWindow window;
    private final List<Language> all;
    private String search = "";

    LanguagePage(OptionsWindow window) {
        super("Language", "options.language", Icons.GLOBE);
        this.window = window;
        all = List.copyOf(mc.getLanguageManager().getLanguages());
    }

    @Override
    protected List<Card.Group> groups(Ui ui) {
        return List.of(new Card.Group("", toggle(ui, Option.FORCE_UNICODE_FONT, Words.english() ? "Minecraft's thinner font, in every language" : "")));
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        if (ui.startsTyping()) {
            ui.focus("language+search");
            ui.scrollToTop("languages");
        }
        search = ui.field("language+search", search, "Search languages", Icons.SEARCH, x + w - 240, y, 240, 34, 40);
        c.text(title(), x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        float top = y + 48;
        top += Card.groups(ui, groups(ui), x, top, w);
        float view = y + h - top + Menu.MARGIN;
        String wanted = search.strip().toLowerCase(Locale.ROOT);
        List<Language> shown = all.stream().filter(each -> each.toString().toLowerCase(Locale.ROOT).contains(wanted)).toList();
        if (shown.isEmpty()) {
            c.centred("No language matches \u201c" + search.strip() + "\u201d", x + w / 2, top + view / 2 - 40, 14, Weight.MEDIUM, Theme.MUTED);
            return;
        }
        ui.beginScroll("languages", x, top, w + 14, view);
        float listH = shown.size() * ROW + 8, at = top + 4;
        c.rect(x, top, w, listH, 10, Theme.CARD);
        c.border(x, top, w, listH, 10, 1, Theme.HAIRLINE);
        for (Language each : shown) {
            boolean mine = each.getCode().equals(options.language);
            if (ui.hit(x + 4, at, w - 8, ROW)) c.rect(x + 4, at, w - 8, ROW, 6, Theme.RAISED);
            c.text(c.fit(each.toString(), w - 64, Ui.BODY, Weight.MEDIUM), x + SettingRows.PAD, at + ROW / 2, Ui.BODY, mine ? Theme.TEXT : Theme.SOFT);
            if (mine) c.icon(Icons.CHECK, x + w - 26, at + ROW / 2, 16, Theme.accent());
            if (ui.clicked(x + 4, at, w - 8, ROW) && !mine) {
                // What was changed from the search first: the video settings are read again in the new language.
                window.leave(() -> window.later("Loading language", () -> use(each)));
            }
            at += ROW;
        }
        ui.endScroll("languages", x, top, w + 14, view, listH + 8);
    }

    /** Only the words are loaded again. Minecraft loads every texture and sound too, which takes seconds and changes nothing. */
    private void use(Language language) {
        LanguageManager languages = mc.getLanguageManager();
        languages.setLanguage(language);
        options.language = language.getCode();
        languages.reload(mc.getResourceManager());
        mc.textRenderer.setUnicode(languages.isUnicode() || options.forceUnicodeFont);
        mc.textRenderer.setBidirectional(languages.isBidirectional());
        options.save();
    }

    @Override
    boolean searches() {
        return true;
    }

    @Override
    boolean back() {
        boolean had = !search.isEmpty();
        search = "";
        return had;
    }
}
