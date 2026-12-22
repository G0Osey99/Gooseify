package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.setting.Text;
import dev.gooseify.client.ui.Menu;
import dev.gooseify.client.util.Server;
import org.lwjgl.input.Keyboard;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Joins a game from a list, with the command a player would type. */
public final class Quickplay extends Module {
    private static final int RECENT = 4;
    private static final long AGAIN_MS = 1000;

    final Key key = key("key", "Open the list", Keyboard.KEY_N).about("It's also the menu's Play page");
    // Kept with the settings, but changed on the page itself.
    private final Text pinned = text("pinned", "Pinned", "", 1000).when(() -> false);
    private final Text recent = text("recent", "Recent", "", 400).when(() -> false);

    private final PlayPage page = new PlayPage(this);
    private long sentAt;

    Quickplay() {
        super("quickplay", "Quickplay", "Join any game from a list", Icons.PLAY, Category.HYPIXEL, true);
        keywords("play join game mode queue bed wars skywars duels menu");
    }

    PlayPage page() {
        return page;
    }

    @Override
    public void keyPressed(int code) {
        if (key.matches(code) && Server.onHypixel()) Menu.open(page);
    }

    List<PlayList.Mode> pinned() {
        return modes(pinned);
    }

    List<PlayList.Mode> recent() {
        return modes(recent);
    }

    private static List<PlayList.Mode> modes(Text from) {
        return Stream.of(from.get().split(",")).map(PlayList::byId).filter(java.util.Objects::nonNull).distinct().toList();
    }

    private static void save(Text to, List<PlayList.Mode> modes) {
        to.set(String.join(",", modes.stream().map(PlayList.Mode::id).toList()));
    }

    void togglePin(PlayList.Mode mode) {
        List<PlayList.Mode> next = new ArrayList<>(pinned());
        if (!next.remove(mode)) next.add(mode);
        save(pinned, next);
    }

    void play(PlayList.Mode mode) {
        long now = System.currentTimeMillis();
        if (mc.player == null || !Server.onHypixel() || now - sentAt < AGAIN_MS) return;
        sentAt = now;
        List<PlayList.Mode> next = new ArrayList<>(recent());
        next.remove(mode);
        next.addFirst(mode);
        save(recent, next.subList(0, Math.min(RECENT, next.size())));
        mc.openScreen(null);
        mc.player.sendChat("/play " + mode.id());
    }
}
