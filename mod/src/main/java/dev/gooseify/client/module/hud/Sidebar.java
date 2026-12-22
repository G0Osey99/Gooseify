package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.GameText;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.ScoreboardScore;
import net.minecraft.scoreboard.team.Team;
import net.minecraft.text.Formatting;

import java.util.ArrayList;
import java.util.List;

/** The server's scoreboard in place of vanilla's, in Minecraft's font since servers draw with its symbols. */
public final class Sidebar extends HudModule {
    /** Units to one pixel of Minecraft's font: the size it has at the normal interface size. */
    private static final float PIXEL = 2;
    private static final int MOST = 15, LINE = 9, SIDE = 3, TITLE = 12, FOOT = 2;

    private record Line(String text, String score, int scoreWidth) {
    }

    private final Toggle shown = toggle("show", "Show it on screen", true).about("Turned off, there is no scoreboard at all");
    private final Toggle numbers = toggle("numbers", "Red numbers", false);
    private final Toggle shadow = toggle("shadow", "Text shadow", false);
    private final Toggle background = toggle("background", "Background", true).group("Background");
    private final Colour backgroundColour = colour("background-colour", "Colour", 0x73101011).group("Background").when(background::on);
    private final Toggle titleBackground = toggle("title-background", "Title background", true).group("Background");
    private final Colour titleColour = colour("title-colour", "Title colour", 0x59101011).group("Background").when(titleBackground::on);
    private final Slider radius = slider("radius", "Corner radius", 5, 0, 12, 1).unit(" px").group("Background")
            .when(() -> background.on() || titleBackground.on());

    private String title = "";
    private int titleWidth, inner;
    private List<Line> lines = List.of();
    private boolean real;

    public Sidebar() {
        super("scoreboard", "Scoreboard", "Move and restyle the sidebar", Icons.LAYOUT_LIST, Category.HUD, true, Spots.scoreboard());
        keywords("sidebar numbers scores red hide");
        boxShownBy(shown);
    }

    @Override
    public void tick() {
        ScoreboardObjective objective = objective();
        real = objective != null;
        if (real) read(objective);
    }

    /** The one vanilla would show: the player's team colour can have its own. */
    private static ScoreboardObjective objective() {
        Scoreboard scoreboard = mc.world.getScoreboard();
        Team team = scoreboard.getTeamOfMember(mc.player.getName());
        int colour = team == null ? -1 : team.getColor().getId();
        ScoreboardObjective own = colour >= 0 ? scoreboard.getDisplayObjective(3 + colour) : null;
        return own != null ? own : scoreboard.getDisplayObjective(1);
    }

    private void read(ScoreboardObjective objective) {
        Scoreboard scoreboard = objective.getScoreboard();
        // Lowest first, and names from # up are hidden, as in vanilla.
        List<ScoreboardScore> scores = new ArrayList<>();
        for (ScoreboardScore score : scoreboard.getScores(objective)) {
            if (score.getOwner() != null && !score.getOwner().startsWith("#")) scores.add(score);
        }
        List<Line> next = new ArrayList<>(MOST);
        for (int i = scores.size() - 1; i >= Math.max(0, scores.size() - MOST); i--) {
            ScoreboardScore score = scores.get(i);
            next.add(line(Team.getMemberDisplayName(scoreboard.getTeamOfMember(score.getOwner()), score.getOwner()), score.get()));
        }
        set(objective.getDisplayName(), next);
    }

    private Line line(String text, int score) {
        String number = numbers.on() ? Formatting.RED.toString() + score : "";
        return new Line(text, number, mc.textRenderer.getWidth(number));
    }

    private void set(String newTitle, List<Line> newLines) {
        TextRenderer font = mc.textRenderer;
        title = newTitle;
        lines = newLines;
        titleWidth = font.getWidth(title);
        inner = titleWidth;
        for (Line line : lines) inner = Math.max(inner, font.getWidth(line.text) + (line.scoreWidth > 0 ? 6 + line.scoreWidth : 0));
    }

    private void sample() {
        String[] text = {"\u00a7712/22/26  \u00a78m24B", "", "Next Event: \u00a7a3:42", " ", "\u00a7cR \u00a7fRed: \u00a7a\u00a7l\u2713", "\u00a79B \u00a7fBlue: \u00a7a\u00a7l\u2713 \u00a77YOU",
                "\u00a7aG \u00a7fGreen: \u00a7a1", "\u00a7eY \u00a7fYellow: \u00a7c\u00a7l\u2717", "  ", "Kills: \u00a7a4", "\u00a7ewww.hypixel.net"};
        List<Line> made = new ArrayList<>(text.length);
        for (int i = 0; i < text.length; i++) made.add(line(text[i], text.length - i));
        set("\u00a7e\u00a7lBED WARS", made);
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        // The editor shows the server's own if there is one, since its size is what matters there.
        if (sample && !real) sample();
        else if (!real || !sample && !shown.on()) return false;
        width = (inner + SIDE * 2) * PIXEL;
        height = (TITLE + lines.size() * LINE + FOOT) * PIXEL;
        return true;
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        float titleHeight = TITLE * PIXEL, r = radius.asFloat();
        if (background.on()) c.rect(0, 0, width, height, r, backgroundColour.argb());
        if (titleBackground.on()) {
            // Rounded where it meets the panel's corners, square where it meets the lines.
            c.clip(0, 0, width, titleHeight);
            c.rect(0, 0, width, background.on() ? titleHeight + r * 2 : titleHeight, r, titleColour.argb());
            c.unclip();
        }
        GameText.draw(c, 0, 0, PIXEL, font -> {
            font.draw(title, SIDE + (inner - titleWidth) / 2, 2, 0xFFFFFFFF, shadow.on());
            int y = TITLE + 1;
            for (Line line : lines) {
                font.draw(line.text, SIDE, y, 0xFFFFFFFF, shadow.on());
                if (line.scoreWidth > 0) font.draw(line.score, SIDE + inner - line.scoreWidth, y, 0xFFFFFFFF, shadow.on());
                y += LINE;
            }
        });
    }
}
