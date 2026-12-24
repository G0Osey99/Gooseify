package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import net.minecraft.client.options.GameOptions.Option;
import net.minecraft.world.Difficulty;
import net.minecraft.world.WorldData;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** What Minecraft has on the options screen itself. */
final class GamePage extends OptionPage {
    private static final float DIFFICULTIES = 300;

    private final GooseScreen screen;
    private final VideoPage video;

    /** {@code video} can be null. */
    GamePage(GooseScreen screen, VideoPage video) {
        super("Game", "key.categories.gameplay", Icons.GAMEPAD_2);
        this.screen = screen;
        this.video = video;
    }

    @Override
    protected List<Card.Group> groups(Ui ui) {
        List<Card.Row> often = new ArrayList<>(List.of(fov(ui)));
        if (video != null) often.addAll(video.rows(ui, "minecraft.render_distance", "minecraft.max_frame_rate", "minecraft.gui_scale", "minecraft.brightness"));
        often.add(slider(ui, Option.SENSITIVITY, 0, 200, "%", 200));
        List<Card.Group> groups = new ArrayList<>(List.of(new Card.Group("Changed most often", false, often)));
        groups.addAll(others(ui));
        return groups;
    }

    /** Without what's on another page too. */
    @Override
    List<Found> find(Ui ui, String search, boolean deep) {
        List<Card.Group> mine = new ArrayList<>(List.of(new Card.Group("", fov(ui))));
        mine.addAll(others(ui));
        return List.of(new Found(title(), matching(mine, search, deep), () -> {
        }));
    }

    private Card.Row fov(Ui ui) {
        String name = Words.english() ? "Field of view" : Words.of("options.fov");
        return slider(ui, Option.FOV, name, 30, 110, "", 80).words("fov");
    }

    private List<Card.Group> others(Ui ui) {
        List<Card.Group> groups = new ArrayList<>();
        if (mc.world != null) groups.add(new Card.Group("World", difficulty(ui)));
        Card.Row effect = Card.button(ui, "effect", "Super secret settings", "A strange look for the world, another one each time", "Surprise me",
                () -> screen.later(mc.gameRenderer::nextShader));
        groups.add(new Card.Group("Other",
                toggle(ui, Option.REDUCED_DEBUG_INFO, "Hides where you are from F3"),
                effect.when(mc.world != null),
                // On in a new install, but nobody wants that back.
                toggle(ui, Option.SNOOPER_ENABLED, "Lets Minecraft collect details about this computer").reset(false, null)));
        return groups;
    }

    private Card.Row difficulty(Ui ui) {
        WorldData world = mc.world.getData();
        boolean alone = mc.isSingleplayer(), hardcore = world.isHardcore(), locked = world.isDifficultyLocked();
        String about = !alone ? "The server decides" : hardcore ? "Always hard in this mode" : locked ? "Locked for this world" : "For this world";
        String[] names = Arrays.stream(Difficulty.values()).map(each -> Words.of(each.getKey())).toArray(String[]::new);
        int at = mc.world.getDifficulty().getId();
        boolean lockable = alone && !hardcore && !locked;
        return new Card.Row("difficulty", Words.of("options.difficulty"), about, DIFFICULTIES + 40, (right, mid) -> {
            int next = ui.segments("difficulty", names, at, right - DIFFICULTIES - (lockable ? 36 : 0), mid - Ui.CONTROL / 2, DIFFICULTIES);
            if (next != at) world.setDifficulty(Difficulty.byId(next));
            if (lockable && ui.iconButton("lock", Icons.LOCK, "Lock the difficulty", right - 28, mid - 14, 28, Theme.MUTED)) {
                screen.ask(new Sheet(Words.of("difficulty.lock.title"), Words.say("difficulty.lock.question", Words.of(world.getDifficulty().getKey())))
                        .answer("Lock it", Ui.Style.DANGER, () -> world.setDifficultyLocked(true)).cancel());
            }
        }).when(lockable);
    }
}
