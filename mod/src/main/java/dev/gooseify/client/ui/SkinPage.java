package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import net.minecraft.client.gui.screen.game.inventory.SurvivalInventoryScreen;
import net.minecraft.client.render.model.PlayerModelPart;
import net.minecraft.client.render.platform.GlStateManager;

import java.util.Arrays;
import java.util.List;

final class SkinPage extends OptionPage {
    private static final float PREVIEW = 240;

    SkinPage() {
        super("Skin", "options.skinCustomisation", Icons.SHIRT);
    }

    @Override
    protected List<Card.Group> groups(Ui ui) {
        return List.of(new Card.Group("", false, Arrays.stream(PlayerModelPart.values()).map(part -> {
            String name = Words.plain(part.getName().getFormattedString());
            boolean shown = options.getPlayerModelParts().contains(part);
            return Card.toggle(ui, "skin+" + part.getKey(), name, "", shown, on -> options.setPlayerModelPart(part, on)).reset(!shown, () -> options.setPlayerModelPart(part, true));
        }).toList()));
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        c.text(title(), x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        List<Card.Row> parts = groups(ui).getFirst().rows();
        float top = y + 48;
        if (mc.player == null) {
            Card.draw(ui, parts, x, top, w);
            return;
        }
        float used = Card.draw(ui, parts, x, top, w - PREVIEW - 14), px = x + w - PREVIEW;
        c.rect(px, top, PREVIEW, used, 10, Theme.CARD);
        c.border(px, top, PREVIEW, used, 10, 1, Theme.HAIRLINE);
        // In pixels, looking at the mouse as in the inventory.
        float s = c.scale(), localX = c.localX(ui.mouseX), localY = c.localY(ui.mouseY);
        int feetX = Math.round(ui.mouseX - (localX - px - PREVIEW / 2) * s), feetY = Math.round(ui.mouseY - (localY - top - used + 28) * s);
        float eyesY = feetY - 220 * s;
        c.raw(() -> {
            // It leaves both to the screen it's on, and the canvas has them off: the player's back would show over the front.
            GlStateManager.enableDepthTest();
            GlStateManager.enableAlphaTest();
            SurvivalInventoryScreen.renderEntity(feetX, feetY, Math.round(130 * s), (feetX - ui.mouseX) / 4, (eyesY - ui.mouseY) / 4, mc.player);
        });
    }
}
