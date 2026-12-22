package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.hud.Spots;
import dev.gooseify.core.data.Quests;
import dev.gooseify.core.game.Snapshot;

/** Your Bed Wars quests. Not during a game, which is no time to read a list. */
final class QuestsHud extends PanelHud {
    QuestsHud() {
        super("quests", "Quests", "Daily and weekly progress", Icons.LIST_CHECKS, false, Spots.quests());
        keywords("daily weekly challenges");
        styled();
    }

    @Override
    protected boolean build(Panel panel, Snapshot now, boolean sample) {
        Quests.View view = now.quests();
        if (!view.ready() || !sample && now.place() == dev.gooseify.core.parse.Place.GAME) return false;
        int soft = style().label.argb();
        long done = view.quests().stream().filter(q -> q.status() == Quests.Status.DONE).count();
        panel.header(Icons.LIST_CHECKS, "Quests", done + " of " + view.quests().size() + " done");
        Panel.Grid grid = panel.grid(new Panel.Grid(18, false, false, true));
        boolean weekly = false;
        for (Quests.Quest quest : view.quests()) {
            if (quest.weekly() && !weekly) {
                weekly = true;
                grid.row(Runs.of("Weekly", soft));
            }
            switch (quest.status()) {
                case DONE -> grid.row(Runs.of(quest.name(), Theme.GOOD), Runs.of("Done", Theme.GOOD));
                case ACTIVE -> grid.row(Runs.of(quest.name(), style().text.argb()), Runs.of(quest.progress() + "/" + quest.target(), style().text.argb()));
                case NOT_STARTED -> grid.row(Runs.of(quest.name(), soft), Runs.of("Not started", soft));
            }
        }
        return true;
    }
}
