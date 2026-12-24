package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Icons;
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
    protected List<Card.Group> groups(Ui ui) {
        List<Card.Row> others = new ArrayList<>();
        for (SoundCategory category : SoundCategory.values()) if (category != SoundCategory.MASTER) others.add(row(ui, category));
        return List.of(new Card.Group("", row(ui, SoundCategory.MASTER)), new Card.Group("One by one", false, others));
    }

    private Card.Row row(Ui ui, SoundCategory category) {
        float volume = options.getSoundCategoryVolume(category);
        String shown = volume == 0 ? Words.of("options.off") : Math.round(volume * 100) + "%";
        return Card.slider(ui, "sound+" + category.getName(), Words.of("soundCategory." + category.getName()), "", volume, 100, shown, i -> i, to -> set(category, to))
                .reset(volume != 1, () -> set(category, 1));
    }

    private void set(SoundCategory category, float to) {
        options.setSoundCategoryVolume(category, to);
        moved = true;
        changed();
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
