package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.ui.Notices;
import net.minecraft.client.gui.ChatMessage;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.game.ChatScreen;
import net.minecraft.client.gui.screen.menu.multiplayer.DownloadingTerrainScreen;
import net.minecraft.text.Formatting;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Changes how chat looks and what it keeps. It never sends anything. */
public final class Chat extends Module {
    private static final int VANILLA_HISTORY = 100;
    private static final long SLIDE = 150;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter HALF_DAY = DateTimeFormatter.ofPattern("h:mm a", Locale.ROOT);

    private final Toggle stack = toggle("stack", "Stack repeated messages", true).group("Messages").about("One line with a count, such as (x3)");
    private final Toggle blank = toggle("blank", "Hide blank lines", false).group("Messages").about("Servers send them to space things out");
    private final Toggle time = toggle("time", "Show the time", false).group("Messages");
    private final Toggle day = toggle("day", "24-hour clock", true).group("Messages").when(time::on);
    private final Toggle copy = toggle("copy", "Copy by clicking", true).group("Messages").about("Hold Ctrl, or Cmd on a Mac, and click a message");
    private final Toggle keep = toggle("keep", "Keep it when you leave", true).group("History").about("Minecraft clears chat at the title screen");
    private final Slider history = slider("history", "Lines to keep", 1000, 100, 5000, 100).group("History");
    private final Toggle typing = toggle("typing", "Keep typing between servers", false).group("History").about("What you were typing comes back after the loading screen");
    private final Slider background = slider("background", "Background", 100, 0, 100, 5).unit("%").group("Look").about("Of Minecraft's own");
    private final Toggle smooth = toggle("smooth", "Slide new messages in", false).group("Look");

    private final ChatStack lines = new ChatStack();
    /** What each line said before we added to it, by its number, for copying. */
    private final Map<Integer, String> said = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, String> eldest) {
            return size() > history.asInt();
        }
    };
    private boolean repeat;
    private long slideFrom;
    private int slideLines;
    private String draft;

    public Chat() {
        super("chat", "Chat", "Stacks repeats and keeps more", Icons.MESSAGE_SQUARE, Category.UTILITY, true);
        keywords("compact timestamp transparent history copy spam");
    }

    // --- Messages ---

    public record Arrival(Text text, int id) {
    }

    /** What to show for a new message, or null for nothing. Ones with a number already belong to somebody else. */
    public Arrival arrive(Text message, int id) {
        if (id != 0) return new Arrival(message, id);
        String formatted = message.getFormattedString();
        String plain = Formatting.strip(formatted);
        boolean words = ChatStack.stackable(plain);
        if (!words && blank.on() && plain.isBlank()) return null;
        ChatStack.Line line = stack.on() && words ? lines.add(formatted, System.currentTimeMillis()) : new ChatStack.Line(lines.nextId(), 1);
        repeat = line.count() > 1;
        said.put(line.id(), plain);
        if (!time.on() && line.count() == 1) return new Arrival(message, line.id());
        Text shown = new LiteralText("");
        if (time.on()) shown.append(grey("[" + LocalTime.now().format(day.on() ? DAY : HALF_DAY) + "] "));
        shown.append(message);
        if (line.count() > 1) shown.append(grey(" (x" + line.count() + ")"));
        return new Arrival(shown, line.id());
    }

    private static Text grey(String text) {
        return new LiteralText(text).setStyle(new Style().setColor(Formatting.GRAY));
    }

    /**
     * When Minecraft lays its chat out again it adds every line anew, and would first remove the ones that have a
     * number, which is all of ours. True for those, even after this is turned off.
     */
    public static boolean numbered(int id) {
        return ChatStack.owns(id);
    }

    public void cleared() {
        lines.clear();
        said.clear();
    }

    /** True if the click was used. */
    public boolean clicked(ChatMessage line) {
        if (!active() || !copy.on() || line == null || !Screen.isControlDown()) return false;
        String text = textOf(line);
        Screen.setClipboard(text);
        Notices.show(Notices.Kind.GOOD, "Copied", text.strip());
        return true;
    }

    /** The whole message, though a line on screen can be one of several it was split into. */
    public String textOf(ChatMessage line) {
        String text = said.get(line.getId());
        return text == null ? Formatting.strip(line.getText().getFormattedString()) : text;
    }

    // --- History ---

    public int history() {
        return active() ? history.asInt() : VANILLA_HISTORY;
    }

    public boolean keepsHistory() {
        return active() && keep.on();
    }

    /** The screen to open instead of this one. It puts what the player was typing back after a loading screen. */
    public Screen opening(Screen now, Screen next, String typed) {
        if (!active() || !typing.on()) return next;
        if (now instanceof ChatScreen && next instanceof DownloadingTerrainScreen) draft = typed;
        else if (next != null) draft = null;
        if (!(now instanceof DownloadingTerrainScreen) || next != null) return next;
        String text = draft;
        draft = null;
        return text == null || mc.player == null || mc.player.getHealth() <= 0 ? null : new ChatScreen(text);
    }

    // --- Look ---

    public int background(int argb) {
        if (!active() || background.asInt() == 100) return argb;
        return Math.round((argb >>> 24) * background.asFloat() / 100) << 24 | argb & 0xFFFFFF;
    }

    public void added(int count) {
        if (!smooth.on() || repeat || !active()) return;
        slideFrom = System.currentTimeMillis();
        slideLines = Math.min(count, 5);
    }

    /** How far down to draw the chat, in lines, while a new message slides in. */
    public float slide() {
        if (slideLines == 0 || !active()) return 0;
        float t = (System.currentTimeMillis() - slideFrom) / (float) SLIDE;
        if (t >= 1 || Modules.GENERAL.reduceMotion.on()) {
            slideLines = 0;
            return 0;
        }
        return slideLines * (1 - t) * (1 - t);
    }
}
