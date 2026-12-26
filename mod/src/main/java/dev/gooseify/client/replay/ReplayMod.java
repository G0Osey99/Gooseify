package dev.gooseify.client.replay;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.hud.Spots;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Text;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.ui.Notices;
import dev.gooseify.client.util.Keys;

import java.util.List;

/** Records games to watch again from anywhere in them. The box says that it's recording. */
public final class ReplayMod extends TextHud {
    private static final String SOUND = "Sound from your computer";

    final Toggle automatic = toggle("automatic", "Record every game", true).about("On servers. In Hypixel's lobbies it waits for a game to start");
    private final Toggle shown = toggle("shown", "Show that it's recording", true);
    final Toggle apps = toggle("apps", "Record your other apps too", false).group(SOUND).when(Overheard::isPossible).everywhere()
            .about("Switch each off when you watch. In a call, that's your friends' voices too. 1 MB a minute each");
    final Text without = text("apps-without", "Apps to leave out", "", 200).placeholder("Chrome, Slack").group(SOUND).when(() -> Overheard.isPossible() && apps.on()).everywhere()
            .about("Their names, with commas between them");
    final Toggle microphone = toggle("microphone", "Record your microphone", false).group(SOUND).when(Overheard::isPossible).everywhere()
            .about("Your own voice, by itself too. Even while you're muted in a call");
    private final Key record = key("record", "Start or stop", Key.NONE).group("Controls").about("From where you are, in singleplayer too");
    public final Key mark = key("mark", "Mark this moment", Keys.M).group("Controls").about("To find it again, here or in a replay. Kills, beds and deaths in Bed Wars are marked for you").inReplays(true);
    /** For the viewer only. */
    public final Key play = watching("play", "Play or pause", Keys.P), back = watching("back", "5 seconds back", Keys.LEFT), on = watching("on", "5 seconds on", Keys.RIGHT),
            slower = watching("slower", "Slower", Keys.DOWN), faster = watching("faster", "Faster", Keys.UP),
            tickBack = watching("tick-back", "One tick back", Keys.COMMA), tickOn = watching("tick-on", "One tick on", Keys.PERIOD),
            before = watching("before", "Moment before", Keys.B), after = watching("after", "Next moment", Keys.N),
            point = watching("point", "Add a camera point", Keys.C),
            clipFrom = watching("clip-from", "Start a clip here", Keys.I), clipTo = watching("clip-to", "End a clip here", Keys.O),
            hide = watching("hide", "Hide the controls", Keys.H);
    final Slider room = slider("room", "Room for replays", 5, 1, 50, 1).unit(" GB").group("Storage").about("The oldest go first. Ones you rename or keep stay");

    ReplayMod() {
        super("replay", "Replays", "Watch your games again from anywhere", Icons.CLAPPERBOARD, Category.UTILITY, false, Spots.replay(), Layout.LABEL_FIRST);
        keywords("replay record recording video clip camera path export flashback spectate marker sound audio music discord spotify microphone voice");
        boxShownBy(shown);
        styled();
    }

    private Key watching(String id, String name, int code) {
        return key("watch-" + id, name, code).group("While watching a replay").inReplays(false);
    }

    /** What a key can do in the viewer, in the order it's shown. */
    public List<Key> watching() {
        return List.of(play, mark, back, on, tickBack, tickOn, before, after, slower, faster, clipFrom, clipTo, point, hide);
    }

    /** Whether this computer's kind lets it hear other apps. */
    public boolean canRecordApps() {
        return Overheard.isPossible();
    }

    public boolean recordsApps() {
        return canRecordApps() && apps.on();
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
