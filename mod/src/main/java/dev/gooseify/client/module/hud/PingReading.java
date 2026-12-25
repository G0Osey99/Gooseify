package dev.gooseify.client.module.hud;

import dev.gooseify.client.util.Server;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.ServerListEntry;

/**
 * Chooses the ping to show from what the client has already been told. The player list is best, but Hypixel puts 1 or 0
 * there in its games, and every server says 0 until it has measured. Then the last real figure from this connection
 * stands, and before there is one, what the server list measured.
 */
public final class PingReading {
    private int figure = -1;
    private boolean live;
    private long connection;

    /** A new connection: nothing is known about it yet. */
    void clear() {
        figure = -1;
        live = false;
    }

    /**
     * @param listed   the player's own entry in the player list, or -1 without one
     * @param measured what the server list measured before joining, or 0 or less if it didn't
     */
    void update(int listed, long measured, boolean onHypixel) {
        live = listed > (onHypixel ? 1 : 0);
        if (live) figure = listed;
        else if (figure < 0 && measured > 0) figure = (int) Math.min(measured, 9999);
    }

    /** From what the game knows now. There's nothing to know in singleplayer. */
    public void read(Minecraft mc) {
        if (connection != Joined.at()) {
            connection = Joined.at();
            clear();
        }
        if (mc.isIntegratedServerRunning() || mc.getNetworkHandler() == null) return;
        var entry = mc.getNetworkHandler().getOnlinePlayer(mc.player.getUuid());
        ServerListEntry server = mc.getCurrentServerEntry();
        update(entry == null ? -1 : entry.getPing(), server == null ? -1 : server.ping, Server.onHypixel());
    }

    /** Milliseconds, or -1 if nothing true is known. */
    public int figure() {
        return figure;
    }

    /** Whether that's what the server says now, not something remembered. */
    boolean live() {
        return live;
    }
}
