package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Choice;

public final class ViewBobbing extends Module {
    public enum What {
        HAND("Only your hand"), NOTHING("Nothing");

        private final String label;

        What(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final Choice<What> what = choice("what", "What bobs", What.HAND).about("Needs View Bobbing on in Video Settings");

    public ViewBobbing() {
        super("view-bobbing", "View bobbing", "Keeps the view still", Icons.WAVES, Category.VISUAL, false);
        keywords("bob walk minimal shake");
    }

    public boolean stillWorld() {
        return active();
    }

    public boolean stillHand() {
        return active() && what.is(What.NOTHING);
    }
}
