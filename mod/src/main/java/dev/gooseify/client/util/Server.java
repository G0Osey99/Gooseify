package dev.gooseify.client.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.options.ServerListEntry;

import java.util.Locale;

/** Which server this is. */
public final class Server {
    private static String cachedAddress;
    private static boolean cachedHypixel, pretend;

    private Server() {
    }

    /** The address the player typed, in lower case, or null in single player. */
    public static String address() {
        ServerListEntry entry = Minecraft.getInstance().getCurrentServerEntry();
        return entry == null || entry.ip == null ? null : entry.ip.toLowerCase(Locale.ROOT);
    }

    /** By address, or by what the server calls itself, so another address for Hypixel counts too. */
    public static boolean onHypixel() {
        if (pretend) return true;
        var player = Minecraft.getInstance().player;
        if (player != null && player.getServerBrand() != null && player.getServerBrand().startsWith("Hypixel")) return true;
        ServerListEntry entry = Minecraft.getInstance().getCurrentServerEntry();
        if (entry == null || entry.ip == null) return false;
        if (!entry.ip.equals(cachedAddress)) {
            cachedAddress = entry.ip;
            cachedHypixel = isHypixel(entry.ip);
        }
        return cachedHypixel;
    }

    static boolean isHypixel(String address) {
        String host = address.toLowerCase(Locale.ROOT).trim();
        int port = host.lastIndexOf(':');
        if (port >= 0) host = host.substring(0, port);
        while (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        return host.equals("hypixel.net") || host.endsWith(".hypixel.net") || host.equals("hypixel.io") || host.endsWith(".hypixel.io");
    }

    /** For the test harness, which has no server. */
    public static void pretendHypixel(boolean on) {
        pretend = on;
    }
}
