package dev.gooseify.client.replay;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.hud.Spots;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.ui.Notices;
import dev.gooseify.client.util.Keys;

/** Records games to watch again from anywhere in them. The box says that it's recording. */
public final class ReplayMod extends TextHud {
    final Toggle automatic = toggle("automatic", "Record every game", true).about("On servers. In Hypixel's lobbies it waits for a game to start");
    private final Toggle shown = toggle("shown", "Show that it's recording", true);
    private final Key record = key("record", "Start or stop", Key.NONE).group("Controls").about("From where you are, in singleplayer too");
    private final Key mark = key("mark", "Mark this moment", Keys.M).group("Controls").about("To find it again. Kills, beds and deaths in Bed Wars are marked for you");
    final Slider room = slider("room", "Room for replays", 5, 1, 50, 1).unit(" GB").group("Storage").about("The oldest go first. Ones you rename or keep stay");

    ReplayMod() {
        super("replay", "Replays", "Watch your games again from anywhere", Icons.CLAPPERBOARD, Category.UTILITY, false, Spots.replay(), Layout.LABEL_FIRST);
        keywords("replay record recording video clip camera path export flashback spectate marker");
        boxShownBy(shown);
        styled();
    }

    @Override
    protected String value(boolean sample) {
        return sample ? "4:07" : Recorder.running() ? Replays.clock(Recorder.time()) : null;
    }

    @Override
    protected String label() {
        return "REC";
    }

    @Override
    public void keyPressed(int code) {
        if (record.matches(code)) {
            if (Recorder.running()) Recorder.stop();
            else {
                Recorder.start(true);
                Notices.show(Icons.CIRCLE_DOT, Theme.BAD, "Recording", Key.label(record.get()) + " stops it");
            }
        } else if (mark.matches(code) && Recorder.mark("Marked")) Notices.show(Icons.FLAG, Theme.accent(), "Marked", "At " + Replays.clock(Recorder.time()));
    }
}
