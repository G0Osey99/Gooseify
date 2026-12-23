package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import net.minecraft.client.sound.SoundCategory;
import net.minecraft.client.sound.instance.SimpleSoundInstance;
import net.minecraft.resource.Identifier;

import java.util.ArrayList;
import java.util.List;

final class SoundsPage extends OptionPage {
    private boolean moved;

    SoundsPage() {
        super("Music & sounds", "options.sounds", Icons.VOLUME_2);
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        ui.c.text(title(), x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        List<Card.Row> others = new ArrayList<>();
        for (SoundCategory category : SoundCategory.values()) if (category != SoundCategory.MASTER) others.add(row(ui, category));
        float at = y + 48;
        at += Card.draw(ui, List.of(row(ui, SoundCategory.MASTER)), x, at, w) + 14;
        Card.draw(ui, others, x, at, w);
    }

    private Card.Row row(Ui ui, SoundCategory category) {
        float volume = options.getSoundCategoryVolume(category);
        String shown = volume == 0 ? Words.of("options.off") : Math.round(volume * 100) + "%";
        return Card.slider(ui, "sound+" + category.getName(), Words.of("soundCategory." + category.getName()), "", volume, 100, shown, to -> {
            options.setSoundCategoryVolume(category, to);
            moved = true;
            changed();
        });
    }

    /** A click at the new volume, once the slider is let go. */
    @Override
    void tick(Ui ui) {
        super.tick(ui);
        if (!moved || ui.dragging()) return;
        moved = false;
        mc.getSoundManager().play(SimpleSoundInstance.of(new Identifier("gui.button.press"), 1));
    }
}
