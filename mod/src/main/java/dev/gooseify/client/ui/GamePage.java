package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import net.minecraft.client.options.GameOptions.Option;
import net.minecraft.world.Difficulty;
import net.minecraft.world.WorldData;

import java.util.Arrays;
import java.util.List;

/** What Minecraft has on the options screen itself. */
final class GamePage extends OptionPage {
    private static final float DIFFICULTIES = 300;

    private final GooseScreen screen;

    GamePage(GooseScreen screen) {
        super("Game", "options.title", Icons.GAMEPAD_2);
        this.screen = screen;
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        ui.c.text(title(), x, y + 17, 20, Weight.STRONG, Theme.TEXT);
        float at = y + 48;
        String fov = Words.english() ? "Field of view" : Words.of("options.fov");
        at += Card.draw(ui, List.of(slider(ui, Option.FOV, fov, "", 80, String.valueOf(Math.round(options.fov)))), x, at, w) + 14;
        if (mc.world != null) at += Card.draw(ui, List.of(difficulty(ui)), x, at, w) + 14;
        Card.Row effect = Card.button(ui, "effect", "Super secret settings", "A strange look for the world, another one each time", "Surprise me",
                () -> screen.later(mc.gameRenderer::nextShader));
        Card.draw(ui, List.of(effect.when(mc.world != null),
                toggle(ui, Option.SNOOPER_ENABLED, "Lets Minecraft collect details about this computer")), x, at, w);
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
