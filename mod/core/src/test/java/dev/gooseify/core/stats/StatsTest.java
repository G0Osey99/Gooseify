package dev.gooseify.core.stats;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import dev.gooseify.core.util.Json;
import java.util.List;
import org.junit.jupiter.api.Test;

class StatsTest {
    private static final String S = "\u00a7";

    private static JsonElement json(String text) { return Json.parse(text.replace('\'', '"')); }
    private static int type(String text) { return Duels.typeFrom(text); }

    @Test
    void bedwarsModes() {
        var stats = json("{'Bedwars':{'final_kills_bedwars':100,'eight_two_final_kills_bedwars':30,"
                + "'eight_two_final_deaths_bedwars':10,'eight_two_wins_bedwars':8,'eight_two_losses_bedwars':4,"
                + "'eight_two_winstreak':3,'four_four_beds_lost_bedwars':'x'}}");
        var s = HypixelReply.bedwarsModes(stats);
        assertEquals(3.0, s.get(2).fkdr());
        assertEquals(2.0, s.get(2).wlr());
        assertEquals(3, s.get(2).winstreak());
        assertEquals(-1, s.get(1).winstreak());
        assertEquals(0, s.get(4).bedsLost());
        assertEquals(s, StatsJson.modes(StatsJson.modes(s)));
        assertEquals(1, Bedwars.modeFrom("BEDWARS_EIGHT_ONE"));
        assertEquals(0, Bedwars.modeFrom("BEDWARS_EIGHT_TWO_RUSH"));
        assertEquals("Bed Wars Doubles", new Playing(GameMode.BEDWARS, 0, 2).title());
        assertEquals("Bridge Duels", new Playing(GameMode.DUELS, type("bridge"), 0).title());
        assertEquals("Duels", new Playing(GameMode.DUELS, 0, 0).title());
    }

    @Test
    void duelTypes() {
        var cases = java.util.Map.ofEntries(java.util.Map.entry("DUELS_SW_DUEL", "skywars"),
                java.util.Map.entry("DUELS_MW_DOUBLES", "megawalls"), java.util.Map.entry("DUELS_POTION_DUEL", "nodebuff"),
                java.util.Map.entry("DUELS_CAPTURE_THREES", "bridge"), java.util.Map.entry("BEDWARS_TWO_ONE_DUELS_RUSH", "bedwars"),
                java.util.Map.entry("OP Doubles", "op"), java.util.Map.entry("Bow Spleef Duel", "spleef"),
                java.util.Map.entry("Bow Duel", "bow"), java.util.Map.entry("Stop the Elbow", "overall"),
                java.util.Map.entry("Insane", "overall"));
        cases.forEach((text, id) -> assertEquals(id, Duels.id(type(text)), text));
    }

    @Test
    void titles() {
        int classic = type("classic"), bridge = type("bridge");
        assertEquals("", Duels.title(classic, 49).text());
        assertEquals("Rookie", Duels.title(classic, 50).text());
        assertEquals("Rookie II", Duels.title(classic, 60).text());
        assertEquals("Rookie V", Duels.title(classic, 99).text());
        assertEquals("Iron", Duels.title(classic, 100).text());
        assertEquals("Legend III", Duels.title(classic, 3200).text());
        assertEquals("Rookie", Duels.title(bridge, 25).text());
        assertEquals("Iron V", Duels.title(bridge, 124).text());
        assertEquals("", Duels.title(0, 99).text());
        assertEquals("Rookie", Duels.title(0, 100).text());
        assertEquals("Ascended XIV", Duels.title(classic, 230000).text());
        assertEquals("Ascended L", Duels.title(classic, 2000000000).text());
        assertEquals('2', Duels.title(classic, 1000).color());
    }

    @Test
    void skywarsAndDuels() {
        assertEquals(1, (int) SkyWars.level(0));
        assertEquals(1, (int) SkyWars.level(9));
        assertEquals(2, (int) SkyWars.level(10));
        assertEquals(18, (int) SkyWars.level(26759));
        assertEquals(19, (int) SkyWars.level(26760));
        assertEquals(20.5, SkyWars.level(26760 + 7500));
        var reply = json("{'SkyWars':{'skywars_experience':31760.0,'wins':10,'losses':20,'kills':90,'deaths':30},"
                + "'Duels':{'wins':300,'losses':100,'kills':5,'deaths':4,'current_winstreak':3,'best_overall_winstreak':21,"
                + "'bridge_duel_wins':100,'bridge_duel_losses':40,'bridge_duel_bridge_kills':700,'bridge_duel_kills':1,"
                + "'bridge_doubles_wins':50,'bridge_doubles_losses':10,'best_bridge_winstreak':12,'current_bridge_winstreak':2,"
                + "'boxing_duel_wins':7,'best_winstreak_mode_boxing_duel':4,'current_winstreak_mode_boxing_duel':1,"
                + "'sumo_duel_wins':9,'wins_bedwars':6,'uhc_duel_losses':2}}");
        var sky = HypixelReply.skywars(reply);
        assertEquals(20.0, sky.stars());
        assertEquals(3.0, sky.all().kdr());
        assertEquals(0.5, sky.all().wlr());
        var duels = HypixelReply.duels(reply);
        assertEquals(3.0, duels.of(0).wlr());
        assertEquals(21, duels.of(0).bestWinstreak());
        assertEquals(150, duels.of(type("bridge")).wins());
        assertEquals(700, duels.of(type("bridge")).kills());
        assertEquals(12, duels.of(type("bridge")).bestWinstreak());
        assertEquals(1, duels.of(type("boxing")).winstreak());
        assertEquals(4, duels.of(type("boxing")).bestWinstreak());
        assertEquals(-1, duels.of(type("sumo")).bestWinstreak());
        assertEquals(0, duels.of(type("uhc")).bestWinstreak());
        assertEquals(6, duels.of(type("bed wars")).wins());
        assertEquals(duels, StatsJson.duels(StatsJson.duels(duels)));
        assertEquals(0, HypixelReply.duels(json("{}")).of(0).wins());
        assertEquals(0, HypixelReply.skywars(json("{'SkyWars':{'wins':'many','skywars_experience':null}}")).all().wins());
        assertEquals(0, HypixelReply.duels(JsonNull.INSTANCE).of(3).losses());
        assertEquals(GameMode.DUELS, GameMode.fromId("duels"));
        assertEquals(GameMode.BEDWARS, GameMode.fromId("?"));
    }

    private static SkyWars level(String formatted, String bracketed) {
        var sw = Json.object("skywars_experience", 31760);
        if (formatted != null) sw.add("levelFormatted", Json.element(formatted));
        if (bracketed != null) sw.add("levelFormattedWithBrackets", Json.element(bracketed));
        return HypixelReply.skywars(Json.object("SkyWars", sw));
    }

    @Test
    void levelText() {
        assertEquals(24.0, level(S + "6" + S + "l24\u272f", null).stars());
        assertEquals(14.0, level(S + "1" + S + "61" + S + "e4o...0", null).stars());
        assertEquals(20.0, level(S + "7?", null).stars());
        assertEquals(S + "b[24\u272f]", level(S + "b24\u272f", S + "b[24\u272f] ").levelText());
        assertEquals(S + "b24\u272f", level(S + "b24\u272f", null).levelText());
        assertEquals(S + "7[20\u272f]", level(null, null).levelText());
        assertEquals(S + "7[0\u272b]", Bedwars.levelText(0));
        assertEquals(S + "7[99\u272b]", Bedwars.levelText(99));
        assertEquals(S + "b[362\u272b]", Bedwars.levelText(362));
        assertEquals(S + "c[" + S + "61" + S + "e0" + S + "a3" + S + "b5" + S + "d\u272b" + S + "5]", Bedwars.levelText(1035));
        assertEquals(S + "7[" + S + "f1184" + S + "7\u272a]", Bedwars.levelText(1184));
        assertEquals(S + "f[2" + S + "e10" + S + "60\u269d]", Bedwars.levelText(2100));
        assertEquals(S + "2[" + S + "a3" + S + "d45" + S + "56\u2725" + S + "2]", Bedwars.levelText(3456));
        assertEquals(S + "9[" + S + "b1" + S + "f0000" + S + "c\u2725" + S + "4]", Bedwars.levelText(10000));
        assertEquals(S + "9[" + S + "b1" + S + "f23456" + S + "c\u2725" + S + "4]", Bedwars.levelText(123456));
    }

    @Test
    void stars() {
        assertEquals(0.0, Bedwars.star(0));
        assertEquals(1.0, Bedwars.star(500));
        assertEquals(4.0, Bedwars.star(500 + 1000 + 2000 + 3500));
        assertEquals(100.0, Bedwars.star(487000));
        assertEquals(302.0, Bedwars.star(487000 * 3 + 500 + 1000));
        assertEquals(0.5, Bedwars.star(250), 0.01);
    }

    @Test
    void urchinReplies() {
        var reply = TagParsers.urchin(json("{'displaynames':{},'players':{'AB-CD':[{'tag_type':'blatant_cheater','reason':'fly'},"
                + "{'tag_type':''}],'ef':[{'tag_type':'confirmed_cheater'},{'tag_type':'closet_cheater'},{'tag_type':'replays_needed'}]}}"))
                .orElseThrow();
        var more = reply.get("ef");
        assertEquals(3, more.size());
        assertNotEquals(more.get(0).shortText(), more.get(1).shortText());
        assertTrue(!more.get(0).info() && more.get(2).info());
        assertTrue(TagParsers.urchin(json("{'error':'x'}")).isEmpty());
        assertTrue(TagParsers.urchin(Json.parse("<html>")).isEmpty());
        var tags = reply.get("abcd");
        assertEquals(1, tags.size());
        assertEquals("BC", tags.get(0).shortText());
        assertEquals("Blatant cheater", tags.get(0).label());
        assertEquals("fly", tags.get(0).reason());
        assertEquals(0xFF5555, tags.get(0).color());
    }

    @Test
    void urchinMonthlyDeltas() {
        String key = "final_kills_bedwars";
        assertEquals(12, TagParsers.findDelta(json("{'stats':{'Bedwars':{'final_kills_bedwars':12}}}"), key).orElseThrow().getAsLong());
        assertEquals(15, TagParsers.findDelta(json("{'a':{'final_kills_bedwars':{'old':10,'new':25}}}"), key).orElseThrow().getAsLong());
        assertTrue(TagParsers.findDelta(json("{'a':{'final_kills_bedwars':{'old':null,'new':25}}}"), key).orElseThrow().isJsonNull());
        assertTrue(TagParsers.findDelta(json("{'a':{'wins_bedwars':3}}"), key).isEmpty());
    }

    @Test
    void xadiaReplies() {
        var reply = TagParsers.xadia(json("{'results':[{'query':'AB-CD','found':true,'uuid':'abcd','tags':["
                + "{'type':'legit_sniper','color':'#00FF00','verified':false},{'type':'closet_cheater','label':'Closet'}]},"
                + "{'query':'ef','found':false,'uuid':'ef','tags':[]}]}")).orElseThrow();
        assertTrue(TagParsers.xadia(json("{}")).isEmpty());
        assertTrue(reply.get("ef").isEmpty());
        var tags = reply.get("abcd");
        assertEquals(2, tags.size());
        assertEquals("LS", tags.get(0).shortText());
        assertEquals(0x00FF00, tags.get(0).color());
        assertFalse(tags.get(0).verified());
        assertEquals("CC", tags.get(1).shortText());
        assertEquals("Closet", tags.get(1).label());
        assertTrue(tags.get(1).verified());
    }

    private static List<Tag> watcher(String reply) {
        return TagParsers.watcher(json(reply), "0123456789ab").orElseThrow();
    }

    @Test
    void watcherReplies() {
        String listed = "{'blacklisted':true,'entry':{'uuid':'0123-4567-89ab','type':['blatant'],'status':['evidenced'],'detail':'killaura'}}";
        var tags = TagParsers.watcher(json(listed), "0123456789AB").orElseThrow();
        assertEquals(1, tags.size());
        assertEquals("BC", tags.get(0).shortText());
        assertTrue(tags.get(0).verified());
        assertEquals("killaura", tags.get(0).reason());
        assertTrue(TagParsers.watcher(json(listed), "ffffffffffff").orElseThrow().isEmpty());
        assertTrue(watcher("{'blacklisted':false}").isEmpty());
        assertTrue(TagParsers.watcher(json("{'error':true}"), "0123456789ab").isEmpty());
        var both = watcher("{'blacklisted':true,'entry':{'uuid':'0123456789ab','type':['blatant','sniper'],'status':['confirmed']}}");
        assertTrue(both.size() == 2 && both.get(0).verified() && both.get(1).shortText().equals("S"));
        var reported = watcher("{'blacklisted':true,'entry':{'uuid':'0123456789ab','type':['blatant'],'status':['reported']}}");
        assertTrue(reported.size() == 1 && !reported.get(0).verified());
        var documented = watcher("{'blacklisted':true,'entry':{'ign':'PlayerA','uuid':'0123456789ab','cheats':['reach','killaura'],'tag_display':'[BC]'}}");
        assertEquals(1, documented.size());
        assertEquals("BC", documented.get(0).shortText());
        assertEquals("reach, killaura", documented.get(0).reason());
        assertTrue(documented.get(0).verified());
    }

    @Test
    void bordicReplies() {
        var tags = TagParsers.bordic(json("{'tags':[{'text':'59ms','tooltip':'Average ping'},"
                + "{'text':'EN','tooltip':'Alternative language: ENGLISH'},"
                + "{'text':'SL','tooltip':'Safelisted by System (8mo1w ago)','color':16711680},"
                + "{'text':'19d','tooltip':'Playtime gap (ended 1mo8h ago)'},"
                + "{'icon':'mdi-alpha-s-circle','tooltip':'Sniper','color':16733525}]}")).orElseThrow();
        assertTrue(TagParsers.bordic(json("{}")).isEmpty());
        assertEquals(3, tags.size());
        assertEquals("SL", tags.get(0).shortText());
        assertTrue(tags.get(0).info());
        assertEquals(0x55FF55, tags.get(0).color());
        assertEquals("19d", tags.get(1).shortText());
        assertTrue(tags.get(1).info());
        assertEquals("S", tags.get(2).shortText());
        assertFalse(tags.get(2).info());
        assertEquals(0xFF5555, tags.get(2).color());
    }
}
