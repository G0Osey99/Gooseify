package dev.gooseify.dev;

import com.mojang.authlib.GameProfile;
import dev.gooseify.client.config.Config;
import dev.gooseify.client.hypixel.StatsEngine;
import dev.gooseify.client.util.Server;
import dev.gooseify.core.Clock;
import dev.gooseify.core.game.GooseifyCore;
import dev.gooseify.core.net.Http;
import dev.gooseify.dev.mixin.ClientPlayerInvoker;
import dev.gooseify.dev.mixin.PlayNetworkHandlerAccessor;
import dev.gooseify.dev.mixin.PlayerInfoInvoker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.RemoteClientPlayerEntity;
import net.minecraft.client.network.PlayerInfo;
import net.minecraft.client.render.texture.HttpTexture;
import net.minecraft.client.resource.skin.DefaultSkinUtils;
import net.minecraft.entity.living.ArmorStandEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.TitlesS2CPacket;
import net.minecraft.network.packet.s2c.play.ChatMessageS2CPacket;
import net.minecraft.resource.Identifier;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.scoreboard.criterion.ScoreboardCriterion;
import net.minecraft.scoreboard.team.Team;
import net.minecraft.text.LiteralText;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;

/** A Bed Wars game made up on this computer, to see the stats HUDs work without Hypixel or a key. Uses no network. */
final class FakeHypixel {
    /** Nobody has these names: some are shown as cheaters, and pictures of this go on the site. Check a new one with Mojang first.
     *  name, team colour and letter, Bed Wars experience, final kills, final deaths, wins, losses, winstreak. */
    private static final String[][] PLAYERS = {
            {"@", "cR", "1032000", "4120", "1630", "1310", "880", "4"},
            {"PondPatroller", "cR", "467000", "610", "590", "240", "310", "0"},
            {"VoidWaddler", "9B", "5766000", "51200", "3920", "9640", "2210", "37"},
            {"MidIsMine_404", "9B", "1957000", "9880", "2400", "2110", "1300", "6"},
            {"DowntimeDuck", "aG", "282000", "210", "330", "70", "150", ""},
            {"TwoBlocksWide_", "aG", "", "", "", "", "", ""},
            {"GanderGambit", "eY", "5040000", "22100", "2950", "4810", "1720", "12"},
            {"MossyMallard_3", "eY", "706000", "1220", "1110", "400", "470", "1"},
    };

    private FakeHypixel() {
    }

    static void start(Minecraft mc) {
        Server.pretendHypixel(true);
        Map<String, String[]> byUuid = new HashMap<>();
        for (String[] p : PLAYERS) byUuid.put(uuid(name(mc, p)).toString().replace("-", ""), p);
        Http http = request -> {
            String url = request.url(), who = url.substring(Math.max(url.lastIndexOf('/'), url.lastIndexOf('=')) + 1);
            try {
                Thread.sleep(250);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (url.contains("mojang")) {
                for (var entry : byUuid.entrySet()) {
                    String[] p = entry.getValue();
                    if (name(mc, p).equalsIgnoreCase(who)) return p[2].isEmpty() ? Http.Response.of(404, "") : Http.Response.of(200, "{\"id\":\"" + entry.getKey() + "\"}");
                }
                return Http.Response.of(404, "");
            }
            if (url.contains("/v2/player")) {
                String[] p = byUuid.get(who);
                return Http.Response.of(200, p == null || p[2].isEmpty() ? "{\"success\":true,\"player\":null}" : player(name(mc, p), p));
            }
            if (url.endsWith("urchin.gg/v3/players")) {
                return Http.Response.of(200, "{\"players\":{\"" + uuid("GanderGambit") + "\":[{\"tag_type\":\"confirmed_cheater\",\"reason\":\"Autoblock\"}],\""
                        + uuid("VoidWaddler") + "\":[{\"tag_type\":\"sniper\",\"reason\":\"Queues after streamers\"}]}}");
            }
            return Http.Response.of(404, "");
        };
        Clock clock = new Clock() {
            @Override
            public long millis() {
                return System.nanoTime() / 1_000_000;
            }

            @Override
            public long epochMillis() {
                return System.currentTimeMillis();
            }
        };
        StatsEngine.start(new GooseifyCore(clock, http, Config.folder().resolve("stats-test"), StatsEngine::settings, Executors.newVirtualThreadPerTaskExecutor()));
    }

    private static String name(Minecraft mc, String[] p) {
        return p[0].equals("@") ? mc.getSession().getUsername() : p[0];
    }

    private static UUID uuid(String name) {
        long bits = name.hashCode() * 0x9E3779B97F4A7C15L;
        return new UUID(bits & ~0xF000L | 0x4000L, bits >>> 2 | 0x8000000000000000L);
    }

    private static String player(String name, String[] p) {
        return "{\"success\":true,\"player\":{\"displayname\":\"" + name + "\",\"stats\":{\"Bedwars\":{\"Experience\":" + p[2]
                + ",\"final_kills_bedwars\":" + p[3] + ",\"final_deaths_bedwars\":" + p[4] + ",\"wins_bedwars\":" + p[5] + ",\"losses_bedwars\":" + p[6]
                + ",\"beds_broken_bedwars\":" + Integer.parseInt(p[5]) * 2 + ",\"beds_lost_bedwars\":" + p[6] + (p[7].isEmpty() ? "" : ",\"winstreak\":" + p[7]) + "}}}}";
    }

    /** Everyone in the player list, on their teams, with a Bed Wars sidebar and a diamond generator nearby. */
    static void game(Minecraft mc) {
        var board = mc.world.getScoreboard();
        Map<UUID, PlayerInfo> online = ((PlayNetworkHandlerAccessor) mc.getNetworkHandler()).dev$onlinePlayers();
        online.clear();
        for (String[] p : PLAYERS) {
            String name = name(mc, p), id = "bw" + p[1];
            UUID uuid = uuid(name);
            PlayerInfo info = new PlayerInfo(new GameProfile(uuid, name));
            ((PlayerInfoInvoker) info).dev$setPing(new int[]{-1, 24, 61, 118, 236, 480, 1204}[online.size() % 7]);
            online.put(uuid, info);
            Team team = board.getTeam(id) != null ? board.getTeam(id) : board.addTeam(id);
            team.setPrefix("\u00a7" + p[1].charAt(0) + "\u00a7l" + p[1].charAt(1) + " \u00a7r\u00a7" + p[1].charAt(0));
            board.addMemberToTeam(name, id);
        }
        sidebar(mc, "&e&lBED WARS", "&712/22/26  &8m12A", "", "&fEmerald II in &a1:22", "", "&cR &fRed: &a\u2713 &7YOU", "&9B &fBlue: &a\u2713",
                "&aG &fGreen: &c\u2717", "&eY &fYellow: &a2", "", "&ewww.hypixel.net");
        String[] signs = {"\u00a7eTier \u00a7cII", "\u00a7b\u00a7lDiamond", "\u00a7eSpawns in \u00a7c18 \u00a7eseconds"};
        for (int i = 0; i < signs.length; i++) {
            ArmorStandEntity stand = new ArmorStandEntity(mc.world, mc.player.x + 4, mc.player.y + 3 - i * 0.3, mc.player.z + 4);
            stand.setCustomName(signs[i]);
            stand.setCustomNameVisible(true);
            stand.setInvisible(true);
            mc.world.forceEntity(-1000 - i, stand);
        }
    }

    /** More players who are only in the list, as in a hub. */
    static void crowd(Minecraft mc, int count) {
        Map<UUID, PlayerInfo> online = ((PlayNetworkHandlerAccessor) mc.getNetworkHandler()).dev$onlinePlayers();
        for (int i = 1; i <= count; i++) {
            String name = "Visitor_" + i;
            online.put(uuid(name), new PlayerInfo(new GameProfile(uuid(name), name)));
        }
    }

    /** Off the list, as the game does with someone who's dead. */
    static void unlist(Minecraft mc, String name) {
        ((PlayNetworkHandlerAccessor) mc.getNetworkHandler()).dev$onlinePlayers().remove(uuid(name));
    }

    /** Health beside the names in the list. */
    static void hearts(Minecraft mc) {
        var board = mc.world.getScoreboard();
        ScoreboardObjective shown = board.createObjective("hp", ScoreboardCriterion.DUMMY);
        shown.setDisplayName("\u00a7cHealth");
        for (String[] p : PLAYERS) board.getScore(name(mc, p), shown).set(20 - p[0].length());
        board.setDisplayObjective(0, shown);
    }

    static void health(Minecraft mc, String name, int points) {
        var board = mc.world.getScoreboard();
        board.getScore(name, board.getDisplayObjective(0)).set(points);
    }

    static void bedLost(Minecraft mc) {
        sidebar(mc, "&e&lBED WARS", "&712/22/26  &8m12A", "", "&fEmerald II in &a1:22", "", "&cR &fRed: &a2 &7YOU", "&9B &fBlue: &a\u2713",
                "&aG &fGreen: &c\u2717", "&eY &fYellow: &a2", "", "&ewww.hypixel.net");
    }

    static void gameTime(Minecraft mc, int seconds) {
        for (int i = 0; i < 3; i++) mc.world.removeEntity(-1000 - i);
        String[] events = {"Diamond II", "Emerald II", "Diamond III", "Emerald III"};
        int next = seconds / 360, in = (next + 1) * 360 - seconds;
        sidebar(mc, "&e&lBED WARS", "&712/22/26  &8m12A", "", String.format("&f%s in &a%d:%02d", events[next], in / 60, in % 60), "", "&cR &fRed: &a\u2713 &7YOU",
                "&9B &fBlue: &a\u2713", "&aG &fGreen: &c\u2717", "&eY &fYellow: &a2", "", "&ewww.hypixel.net");
    }

    static void pregame(Minecraft mc, String map) {
        sidebar(mc, "&e&lBED WARS", "&712/22/26  &8m12A", "", "&fMap: &a" + map, "&fPlayers: &a7/8", "", "&fStarting in &a5s", "", "&fMode: &aDoubles", "", "&ewww.hypixel.net");
    }

    static void bridge(Minecraft mc) {
        sidebar(mc, "&e&lDUELS", "&712/22/26 &8m26CU", "", "&fTime Left: &a14:47", "", "&c[R] &7\u2b24\u2b24\u2b24\u2b24\u2b24", "&9[B] &7\u2b24\u2b24\u2b24\u2b24\u2b24", "",
                "&fKills: &a0", "&fGoals: &a0", "", "&fMode: &aBridge Duel", "&fOverall Winstreak: &a1", "&fMode Winstreak: &a2", "", "&ewww.hypixel.net");
    }

    /** One of the players above, standing in the world. */
    static void player(Minecraft mc, String name, double ahead, double aside) {
        RemoteClientPlayerEntity player = new RemoteClientPlayerEntity(mc.world, new GameProfile(uuid(name), name));
        double yaw = Math.toRadians(mc.player.yaw);
        player.setPosition(mc.player.x - Math.sin(yaw) * ahead + Math.cos(yaw) * aside, mc.player.y, mc.player.z + Math.cos(yaw) * ahead + Math.sin(yaw) * aside);
        player.getSyncedData().update(10, (byte) 0x7F);  // every part of the skin shown
        mc.world.forceEntity(-2000 - name.hashCode() % 1000, player);
    }

    /** A skin made up here. Every pixel has its own shade, so one in the wrong place shows. */
    static void skin(Minecraft mc, String name, String pixels, boolean slim) {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int v = 0; v < 64; v++) {
            for (int u = 0; u < 64; u++) {
                boolean outer = v < 16 ? u >= 32 : v >= 32 && v < 48 || v >= 48 && (u < 16 || u >= 48);
                int check = (u + v) % 2 * 18;
                int colour = outer ? 0xFF000000 | 40 + u * 3 << 16 | 60 + check << 8 | 60 + v * 3 : 0xFF000000 | 205 - check << 16 | 180 - check << 8 | 160 - check;
                boolean drawn = switch (pixels) {
                    case "full", "glass" -> true;
                    // A brim, goggles, a badge, a belt and cuffs.
                    default -> v < 8 ? u >= 40 && u < 48 && v > 1 : v < 16 ? v == 8 || v == 12 && u > 32 && (u < 43 || u > 44)
                            : v < 48 ? v == 46 || v == 38 && u > 20 && u < 23 || v == 37 && u == 21 : v > 61;
                };
                if (outer && pixels.equals("glass")) colour = colour & 0xFFFFFF | 0x80000000;
                if (!outer || drawn) image.setRGB(u, v, colour);
            }
        }
        Identifier id = new Identifier("gooseify-dev", "skin/" + name + pixels + slim);
        HttpTexture texture = new HttpTexture(new File("nothing"), "", DefaultSkinUtils.getDefaultSkin(), null) {
            @Override
            protected void download() {
            }
        };
        mc.getTextureManager().register(id, texture);
        texture.setImage(image);
        GameProfile who = new GameProfile(name.equals("me") ? mc.player.getUuid() : uuid(name), name);
        Map<UUID, PlayerInfo> online = ((PlayNetworkHandlerAccessor) mc.getNetworkHandler()).dev$onlinePlayers();
        PlayerInfo listed = online.computeIfAbsent(who.getId(), missing -> new PlayerInfo(who));
        // You keep the first one you were given, which in singleplayer isn't the one in the list any more.
        PlayerInfo own = name.equals("me") ? ((ClientPlayerInvoker) mc.player).dev$info() : null;
        PlayerInfoInvoker info = (PlayerInfoInvoker) (own == null ? listed : own);
        info.dev$setSkin(id);
        info.dev$setModel(slim ? "slim" : "default");
    }

    private static RemoteClientPlayerEntity standing(Minecraft mc, String name) {
        return (RemoteClientPlayerEntity) mc.world.getEntity(-2000 - name.hashCode() % 1000);
    }

    /** Leather in the team's colour over iron legs and boots, as after a first trip to the shop. */
    static void wear(Minecraft mc, String name, int colour, String held) {
        RemoteClientPlayerEntity player = standing(mc, name);
        player.setEquipment(0, new ItemStack(Item.byKey(held)));
        Item[] armour = {Items.IRON_BOOTS, Items.IRON_LEGGINGS, Items.LEATHER_CHESTPLATE, Items.LEATHER_HELMET};
        for (int i = 0; i < armour.length; i++) {
            ItemStack stack = new ItemStack(armour[i]);
            if (i > 1) Items.LEATHER_HELMET.setColor(stack, colour);
            player.setEquipment(i + 1, stack);
        }
    }

    static void pose(Minecraft mc, String name, float yaw, float pitch) {
        RemoteClientPlayerEntity player = standing(mc, name);
        player.yaw = player.lastYaw = player.headYaw = player.lastHeadYaw = player.bodyYaw = player.lastBodyYaw = yaw;
        player.pitch = player.lastPitch = pitch;
    }

    private static void sidebar(Minecraft mc, String title, String... lines) {
        var board = mc.world.getScoreboard();
        ScoreboardObjective old = board.getObjective("fake");
        if (old != null) board.removeObjective(old);
        ScoreboardObjective shown = board.createObjective("fake", ScoreboardCriterion.DUMMY);
        shown.setDisplayName(title.replace('&', '\u00a7'));
        for (int i = 0; i < lines.length; i++) {
            // As Hypixel does it: the text is a team's prefix and suffix around an invisible owner.
            String owner = "\u00a7" + Integer.toHexString(i) + "\u00a7r", id = "line" + i, text = lines[i].replace('&', '\u00a7');
            Team team = board.getTeam(id) != null ? board.getTeam(id) : board.addTeam(id);
            int cut = Math.min(16, text.length());
            if (cut < text.length() && text.charAt(cut - 1) == '\u00a7') cut--;
            team.setPrefix(text.substring(0, cut));
            team.setSuffix(text.substring(cut));
            board.addMemberToTeam(owner, id);
            board.getScore(owner, shown).set(lines.length - i);
        }
        board.setDisplayObjective(1, shown);
    }

    /** A chat line as if the server had sent it. */
    static void receive(Minecraft mc, String line) {
        mc.getNetworkHandler().handleChatMessage(new ChatMessageS2CPacket(new LiteralText(line.replace('&', '\u00a7'))));
    }

    static void bigTitle(Minecraft mc, String line) {
        mc.getNetworkHandler().handleTitles(new TitlesS2CPacket(TitlesS2CPacket.Type.TITLE, new LiteralText(line.replace('&', '\u00a7'))));
    }
}
