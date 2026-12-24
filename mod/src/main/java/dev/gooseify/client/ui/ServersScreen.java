package dev.gooseify.client.ui;

import dev.gooseify.client.Gooseify;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.gfx.Thumbnail;
import dev.gooseify.client.util.Keys;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.multiplayer.ConnectScreen;
import net.minecraft.client.network.LanServerQueryManager.LanServer;
import net.minecraft.client.network.LanServerQueryManager.LanServerDetector;
import net.minecraft.client.network.LanServerQueryManager.LanServerList;
import net.minecraft.client.network.MultiplayerServerListPinger;
import net.minecraft.client.options.ServerList;
import net.minecraft.client.options.ServerListEntry;
import net.minecraft.client.options.ServerListEntry.ResourcePackStatus;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** The servers in the player's list, and the worlds opened to the network they're on. */
public final class ServersScreen extends FullScreen {
    private static final float ROW = 80, ICON = 52, STATS = 132, BUTTONS = 158;
    /** What Minecraft 1.8.9 calls its way of talking to a server. */
    private static final int PROTOCOL = 47;
    private static final ExecutorService PINGS = Executors.newFixedThreadPool(5, Thread.ofPlatform().daemon().name("Gooseify server ping ", 0).factory());

    private record Icon(String from, Thumbnail picture) {
    }

    private final MultiplayerServerListPinger pinger = new MultiplayerServerListPinger();
    private final Map<ServerListEntry, Icon> icons = new IdentityHashMap<>();
    private ServerList servers;
    private LanServerList found;
    private LanServerDetector detector;
    private List<LanServer> lan = List.of();

    @Override
    public void init() {
        super.init();
        if (servers == null) load();
        if (detector != null) return;
        found = new LanServerList();
        try {
            detector = new LanServerDetector(found);
            detector.start();
        } catch (IOException e) {
            Gooseify.LOG.warn("Can't look for worlds on this network", e);
        }
    }

    private void load() {
        servers = new ServerList(minecraft);
        servers.load();
        chosen = Math.min(chosen, servers.size() - 1);
    }

    @Override
    public void tick() {
        pinger.tick();
        if (found.needsUpdate()) {
            lan = List.copyOf(found.getServers());
            found.markClean();
        }
        super.tick();
    }

    @Override
    public void removed() {
        super.removed();
        if (detector != null) detector.interrupt();
        detector = null;
        pinger.cancel();
        // Whoever hasn't answered yet is asked again on the way back.
        for (int i = 0; i < servers.size(); i++) if (waiting(servers.get(i))) servers.get(i).loaded = false;
        forgetIcons();
    }

    private void forgetIcons() {
        for (Icon icon : icons.values()) if (icon.picture != null) icon.picture.close();
        icons.clear();
    }

    private void refresh() {
        pinger.cancel();
        forgetIcons();
        load();
    }

    @Override
    protected String title() {
        return Words.english() ? "Multiplayer" : Words.of("multiplayer.title");
    }

    @Override
    protected void actions(Ui ui, float right, float mid) {
        String add = Words.of("selectServer.add"), direct = Words.of("selectServer.direct");
        float addW = ui.buttonWidth(add, Icons.PLUS), directW = ui.buttonWidth(direct, Icons.ZAP), y = mid - 18;
        if (ui.button("add", add, Icons.PLUS, right - addW, y, addW, 36, Ui.Style.PLAIN, true)) edit(null);
        if (ui.button("direct", direct, Icons.ZAP, right - addW - directW - 8, y, directW, 36, Ui.Style.PLAIN, true)) direct();
        if (ui.iconButton("refresh", Icons.REFRESH_CW, Words.of("selectServer.refresh"), right - addW - directW - 52, y, 36, Theme.SOFT) || ui.keyTyped(Keys.F5)) refresh();
    }

    @Override
    protected void content(Ui ui, float x, float y, float w, float h) {
        int before = chosen;
        boolean enter = keys(ui, "servers", servers.size() + lan.size(), ROW);
        // With Shift the arrow keys take the server along.
        if (Screen.isShiftDown() && chosen != before && before >= 0 && before < servers.size()) {
            if (chosen < servers.size()) servers.swap(before, chosen);
            else chosen = before;
        }
        ServerListEntry join = null;
        ui.beginScroll("servers", x, y, w + 14, h);
        float at = y;
        for (int i = 0; i < servers.size(); i++) {
            ServerListEntry server = servers.get(i);
            if (ui.c.showing(at, ROW)) {
                if (server(ui, server, i, x, at, w, y)) join = server;
            }
            at += ROW;
        }
        if (servers.size() == 0) {
            nothing(ui, Icons.SERVER, "No servers yet", "Add one, or connect to an address without keeping it", x, y, w);
            at += 160;
        }
        if (!lan.isEmpty()) {
            at += 8;
            at += Card.heading(ui, "On your network", x, at);
            for (int i = 0; i < lan.size(); i++) {
                if (lan(ui, lan.get(i), servers.size() + i, x, at, w)) join = entry(lan.get(i));
                at += ROW - 10;
            }
        }
        ui.endScroll("servers", x, y, w + 14, h, at - y + 24);
        if (enter) join = chosen < servers.size() ? servers.get(chosen) : entry(lan.get(chosen - servers.size()));
        if (join != null) join(join);
    }

    private static ServerListEntry entry(LanServer world) {
        return new ServerListEntry(world.getMotd(), world.getPort(), true);
    }

    private void join(ServerListEntry server) {
        later(() -> minecraft.openScreen(new ConnectScreen(this, minecraft, server)));
    }

    /** True if it's to be joined. */
    private boolean server(Ui ui, ServerListEntry server, int index, float x, float y, float w, float top) {
        Canvas c = ui.c;
        ping(server);
        float h = ROW - 8, mid = y + h / 2, bx = x + w - STATS - BUTTONS;
        boolean open = index == chosen || ui.hit(x, y, w, h);
        boolean join = row(ui, index, x, y, w, h, open && ui.hit(bx, y, BUTTONS - 8, h));
        String handle = "move+" + System.identityHashCode(server);
        if (ui.drag(handle, x, y, bx - x, h)) {
            int to = Math.clamp((int) Math.floor((c.localY(ui.mouseY) - top) / ROW), 0, servers.size() - 1);
            // One place at a time, or a quick drag would trade places with a server further on and leave that one here.
            for (int at = index; at != to; at += Integer.signum(to - at)) servers.swap(at, at + Integer.signum(to - at));
            if (to != index) chosen = to;
        }

        Thumbnail icon = icon(server);
        if (icon != null) {
            icon.draw(c, x + 10, y + 10, ICON, 8);
        } else {
            c.rect(x + 10, y + 10, ICON, ICON, 8, Theme.RAISED);
            c.icon(Icons.SERVER, x + 10 + ICON / 2, mid, 22, Theme.MUTED);
        }
        float left = x + ICON + 26, room = bx - left - 8;
        List<String> said = words(server);
        // With two lines under it the name moves up to make room.
        float first = said.size() > 1 ? y + 17 : mid - 10;
        c.text(c.fit(server.name, room, 15, Weight.STRONG), left, first, 15, Weight.STRONG, Theme.TEXT);
        for (int i = 0; i < said.size(); i++) {
            c.text(c.fit(said.get(i), room, 13, Weight.MEDIUM), left, first + 20 + i * 18, 13, waiting(server) ? Theme.MUTED : server.ping == -1 ? Theme.BAD : Theme.SOFT);
        }
        stats(ui, server, x + w - 16, y, h);

        if (!open) return join;
        if (ui.iconButton("edit" + index, Icons.PENCIL, Words.of("selectServer.edit"), bx, mid - 16, 32, Theme.SOFT)) edit(server);
        if (ui.iconButton("delete" + index, Icons.TRASH_2, Words.of("selectServer.delete"), bx + 34, mid - 16, 32, Theme.SOFT)) delete(server, index);
        String label = Words.english() ? "Join" : Words.of("multiplayer.connect");
        return ui.button("join" + index, label, bx + 72, mid - 16, 76, 32, Ui.Style.ACCENT) || join;
    }

    /** What the server says about itself, in at most two lines, or why it says nothing. */
    private static List<String> words(ServerListEntry server) {
        String said = server.motd == null ? "" : server.motd;
        if (waiting(server)) return List.of("Looking for it\u2026");
        if (server.ping == -1) return List.of(said.contains("resolve") ? "There's no server at this address" : "Can't connect to it right now");
        // Servers centre their words with spaces, for a list as wide as Minecraft's.
        return said.lines().map(line -> line.replaceFirst("^((?:\u00a7.)*)\\s+", "$1").stripTrailing())
                .filter(line -> !Ui.unformatted(line).isBlank()).limit(2).toList();
    }

    private static boolean waiting(ServerListEntry server) {
        return server.ping == -2 || "Pinging...".equals(server.motd);
    }

    private static void stats(Ui ui, ServerListEntry server, float right, float y, float h) {
        Canvas c = ui.c;
        if (waiting(server) || server.ping < 0) return;
        boolean ours = server.protocol == PROTOCOL;
        String players = ours ? Ui.unformatted(server.status) : server.version;
        c.right(c.fit(players, STATS - 24, 13, Weight.MEDIUM), right, y + h / 2 - 10, 13, Weight.MEDIUM, ours ? Theme.TEXT : Theme.BAD);
        if (ui.hit(right - STATS + 16, y, STATS, h / 2)) {
            String about = server.onlinePlayers == null ? "" : server.onlinePlayers;
            ui.tip("players+" + server.ip, ours ? about : server.protocol > PROTOCOL ? "It needs a newer Minecraft" : "It needs an older Minecraft");
        }
        int colour = server.ping < 100 ? Theme.GOOD : server.ping < 200 ? Theme.CAUTION : Theme.BAD;
        String ping = server.ping + " ms";
        c.right(ping, right, y + h / 2 + 11, 13, Weight.MEDIUM, Theme.SOFT);
        c.circle(right - c.width(ping, 13, Weight.MEDIUM) - 11, y + h / 2 + 11, 3.5f, colour);
    }

    private boolean lan(Ui ui, LanServer world, int index, float x, float y, float w) {
        Canvas c = ui.c;
        float h = ROW - 18, mid = y + h / 2, bx = x + w - 92;
        boolean open = index == chosen || ui.hit(x, y, w, h);
        boolean join = row(ui, index, x, y, w, h, open && ui.hit(bx, y, 92, h));
        c.rect(x + 10, y + 10, h - 20, h - 20, 8, Theme.RAISED);
        c.icon(Icons.NETWORK, x + h / 2, mid, 19, Theme.SOFT);
        float left = x + h + 6, room = bx - left - 8;
        c.text(c.fit(world.getMotd(), room, 15, Weight.STRONG), left, mid - 10, 15, Weight.STRONG, Theme.TEXT);
        String address = minecraft.options.hideServerAddress ? Words.say("selectServer.hiddenAddress") : world.getPort();
        c.text(c.fit(address, room, 13, Weight.MEDIUM), left, mid + 11, 13, Theme.SOFT);
        String label = Words.english() ? "Join" : Words.of("multiplayer.connect");
        return open && ui.button("join" + index, label, bx, mid - 16, 76, 32, Ui.Style.ACCENT) || join;
    }

    /** Asks a server who's on it, once. */
    private void ping(ServerListEntry server) {
        if (server.loaded) return;
        server.loaded = true;
        server.ping = -2;
        server.motd = "";
        server.status = "";
        PINGS.submit(() -> {
            try {
                pinger.add(server);
            } catch (UnknownHostException e) {
                server.motd = "\u00a74Can't resolve hostname";
                server.ping = -1;
            } catch (Exception e) {
                server.motd = "\u00a74Can't connect to server.";
                server.ping = -1;
            }
        });
    }

    private Thumbnail icon(ServerListEntry server) {
        String from = server.getIcon();
        Icon now = icons.get(server);
        if (now != null && from != null && from.equals(now.from)) return now.picture;
        if (now != null && now.picture != null) now.picture.close();
        icons.remove(server);
        if (from == null) return null;
        Thumbnail picture = null;
        try {
            picture = decode(from);
        } catch (IOException | RuntimeException e) {
            Gooseify.LOG.warn("The picture of a server in the list can't be read: {}", e.toString());
        }
        icons.put(server, new Icon(from, picture));
        // So it's there right away the next time.
        if (picture != null && server.ping >= 0) servers.save();
        return picture;
    }

    /** Looks at the size first: a small file can hold a picture far too large for the memory. */
    private static Thumbnail decode(String base64) throws IOException {
        try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(Base64.getMimeDecoder().decode(base64)))) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new IOException("not a picture");
            var reader = readers.next();
            try {
                reader.setInput(in);
                if (reader.getWidth(0) != 64 || reader.getHeight(0) != 64) throw new IOException("not 64 by 64 pixels");
                return new Thumbnail(reader.read(0));
            } finally {
                reader.dispose();
            }
        }
    }

    // --- Questions ---

    private String name = "", address = "";
    private int packs;

    /** Null adds one. */
    private void edit(ServerListEntry server) {
        List<ResourcePackStatus> all = List.of(ResourcePackStatus.PROMPT, ResourcePackStatus.ENABLED, ResourcePackStatus.DISABLED);
        String[] labels = {Words.english() ? "Ask me" : Words.of("addServer.resourcePack.prompt"), Words.of("addServer.resourcePack.enabled"), Words.of("addServer.resourcePack.disabled")};
        name = server == null ? "" : server.name;
        address = server == null ? "" : server.ip;
        packs = server == null ? 0 : all.indexOf(server.getResourcePackStatus());
        ask(new Sheet(server == null ? Words.of("selectServer.add") : Words.english() ? "Edit server" : Words.of("addServer.title"), "").body(204, (ui, x, y, w) -> {
            Card.heading(ui, Words.of("addServer.enterIp"), x, y);
            address = ui.field("server+address", address, "play.example.com", Icons.GLOBE, x, y + 22, w, 38, 128);
            Card.heading(ui, Words.of("addServer.enterName"), x, y + 72);
            name = ui.field("server+name", name, address.isBlank() ? Words.say("selectServer.defaultName") : address, Icons.PENCIL, x, y + 94, w, 38, 64);
            Card.heading(ui, Words.english() ? "Its resource packs" : Words.of("addServer.resourcePack"), x, y + 144);
            packs = ui.segments("server+packs", labels, packs, x, y + 168, w);
        }).answer(Words.of(server == null ? "selectServer.add" : "gui.done"), Ui.Style.ACCENT, () -> !address.isBlank(), () -> {
            ServerListEntry kept = server == null ? new ServerListEntry("", "", false) : server;
            boolean moved = !kept.ip.equals(address.strip());
            kept.ip = address.strip();
            kept.name = name.isBlank() ? kept.ip : name.strip();
            kept.setResourcePackStatus(all.get(packs));
            if (server == null) servers.add(kept);
            if (moved) kept.loaded = false;
            servers.save();
            if (server == null) {
                chosen = servers.size() - 1;
                ui.scrollTo("servers", chosen * ROW, ROW + 24);
            }
        }).cancel().typing("server+address"));
    }

    private void direct() {
        address = minecraft.options.lastServer;
        ask(new Sheet(Words.of("selectServer.direct"), Words.english() ? "Joins a server without keeping it in your list" : "").body(38, (ui, x, y, w) ->
                address = ui.field("direct+address", address, "play.example.com", Icons.GLOBE, x, y, w, 38, 128)
        ).answer(Words.english() ? "Join" : Words.of("multiplayer.connect"), Ui.Style.ACCENT, () -> !address.isBlank(), () -> {
            minecraft.options.lastServer = address.strip();
            minecraft.options.save();
            minecraft.openScreen(new ConnectScreen(this, minecraft, new ServerListEntry(Words.say("selectServer.defaultName"), address.strip(), false)));
        }).cancel().typing("direct+address"));
    }

    private void delete(ServerListEntry server, int index) {
        String text = Words.english() ? "\u201c" + server.name + "\u00a7r\u201d comes off your list. You can add it again with its address, " + server.ip
                : "\u201c" + server.name + "\u00a7r\u201d " + Words.say("selectServer.deleteWarning");
        ask(new Sheet(Words.say("selectServer.deleteQuestion"), text).answer(Words.of("selectServer.deleteButton"), Ui.Style.DANGER, () -> {
            servers.remove(index);
            servers.save();
            chosen = -1;
        }).cancel());
    }
}
