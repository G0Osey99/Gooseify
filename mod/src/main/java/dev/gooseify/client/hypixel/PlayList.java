package dev.gooseify.client.hypixel;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Hypixel's games and the names /play knows them by. */
final class PlayList {
    /** id: what goes after /play. */
    record Mode(String id, String name, String game) {
        /** For a list that mixes games: "Bed Wars Solo". */
        String fullName() {
            return name.equals(game) ? name : game + " " + name;
        }

        /** wanted: in lower case. */
        boolean matches(String wanted) {
            String all = (fullName() + " " + id).toLowerCase(Locale.ROOT); // the id has "bedwars" for Dreams too
            String joined = all.replace(" ", "");
            for (String word : wanted.split("\\s+")) if (!all.contains(word) && !joined.contains(word)) return false;
            return true;
        }
    }

    record Game(String name, ItemStack icon, List<Mode> modes) {
    }

    private static final Map<String, Mode> BY_ID = new HashMap<>();

    static final List<Game> GAMES = List.of(
            game("Bed Wars", Items.BED, "bedwars_eight_one", "Solo", "bedwars_eight_two", "Doubles", "bedwars_four_three", "3v3v3v3",
                    "bedwars_four_four", "4v4v4v4", "bedwars_two_four", "4v4", "bedwars_castle", "Castle", "bedwars_practice", "Practice"),
            // Hypixel opens a few of these at a time, and says so in chat when one is closed.
            game("Dreams", Blocks.BEACON, "bedwars_eight_two_rush", "Rush Doubles", "bedwars_four_four_rush", "Rush 4s",
                    "bedwars_eight_two_ultimate", "Ultimate Doubles", "bedwars_four_four_ultimate", "Ultimate 4s",
                    "bedwars_eight_two_lucky", "Lucky Doubles", "bedwars_four_four_lucky", "Lucky 4s",
                    "bedwars_eight_two_voidless", "Voidless Doubles", "bedwars_four_four_voidless", "Voidless 4s",
                    "bedwars_eight_two_armed", "Armed Doubles", "bedwars_four_four_armed", "Armed 4s"),
            game("SkyWars", Items.ENDER_EYE, "solo_normal", "Solo Normal", "solo_insane", "Solo Insane", "teams_normal", "Doubles Normal",
                    "teams_insane", "Doubles Insane", "mega_normal", "Mega", "mega_doubles", "Mega Doubles"),
            game("Duels", Items.DIAMOND_SWORD, "duels_classic_duel", "Classic", "duels_bridge_duel", "Bridge", "duels_bridge_doubles", "Bridge Doubles",
                    "duels_bridge_threes", "Bridge 3v3", "duels_bridge_four", "Bridge 4v4", "duels_sumo_duel", "Sumo", "duels_boxing_duel", "Boxing",
                    "duels_uhc_duel", "UHC", "duels_uhc_doubles", "UHC Doubles", "duels_uhc_four", "UHC 4v4", "duels_uhc_meetup", "UHC Deathmatch",
                    "duels_op_duel", "OP", "duels_op_doubles", "OP Doubles", "duels_sw_duel", "SkyWars", "duels_sw_doubles", "SkyWars Doubles",
                    "bedwars_two_one_duels", "Bed Wars", "duels_potion_duel", "NoDebuff", "duels_combo_duel", "Combo", "duels_bow_duel", "Bow",
                    "duels_bowspleef_duel", "Bow Spleef", "duels_blitz_duel", "Blitz", "duels_mw_duel", "Mega Walls", "duels_parkour_eight", "Parkour",
                    "duels_duel_arena", "Arena"),
            game("The Pit", Blocks.DIRT, "pit", "The Pit"),
            game("SkyBlock", Blocks.GRASS, "skyblock", "SkyBlock"),
            game("Murder Mystery", Items.BOW, "murder_classic", "Classic", "murder_double_up", "Double Up", "murder_assassins", "Assassins",
                    "murder_infection", "Infection"),
            game("TNT Games", Blocks.TNT, "tnt_tntrun", "TNT Run", "tnt_pvprun", "PvP Run", "tnt_bowspleef", "Bow Spleef", "tnt_tntag", "TNT Tag",
                    "tnt_capture", "Wizards"),
            game("Build Battle", Blocks.CRAFTING_TABLE, "build_battle_solo_normal", "Solo", "build_battle_teams_normal", "Teams",
                    "build_battle_solo_pro", "Pro", "build_battle_guess_the_build", "Guess the Build", "build_battle_speed_builders", "Speed Builders"),
            game("Wool Games", Blocks.WOOL, "wool_wool_wars_two_four", "Wool Wars", "wool_sheep_wars_two_six", "Sheep Wars",
                    "wool_capture_the_wool_two_twenty", "Capture the Wool"),
            game("Arcade", Items.SLIME_BALL, "arcade_party_games_1", "Party Games", "arcade_dropper", "Dropper", "arcade_disasters", "Disasters",
                    "arcade_pixel_party", "Pixel Party", "arcade_mini_walls", "Mini Walls", "arcade_hole_in_the_wall", "Hole in the Wall",
                    "arcade_farm_hunt", "Farm Hunt", "arcade_simon_says", "Hypixel Says", "arcade_soccer", "Football", "arcade_bounty_hunters", "Bounty Hunters",
                    "arcade_hide_and_seek_prop_hunt", "Prop Hunt", "arcade_hide_and_seek_party_pooper", "Party Pooper", "arcade_dragon_wars", "Dragon Wars",
                    "arcade_ender_spleef", "Ender Spleef", "arcade_throw_out", "Throw Out", "arcade_pixel_painters", "Pixel Painters",
                    "arcade_creeper_defense", "Creeper Attack", "arcade_starwars", "Galaxy Wars", "arcade_day_one", "Blocking Dead"),
            game("Zombies", Items.ROTTEN_FLESH, "arcade_zombies_dead_end", "Dead End", "arcade_zombies_bad_blood", "Bad Blood",
                    "arcade_zombies_alien_arcadium", "Alien Arcadium", "arcade_zombies_prison", "Prison"),
            game("UHC", Items.GOLDEN_APPLE, "uhc_solo", "Solo", "uhc_teams", "Teams", "speed_solo_normal", "Speed Solo", "speed_team_normal", "Speed Teams"),
            game("Mega Walls", Blocks.SOUL_SAND, "mw_standard", "Standard", "mw_face_off", "Faceoff"),
            game("Blitz", Items.BLAZE_POWDER, "blitz_solo_normal", "Solo", "blitz_teams_normal", "Teams"),
            game("Cops and Crims", Blocks.IRON_BARS, "mcgo_normal", "Defusal", "mcgo_deathmatch", "Deathmatch", "mcgo_gungame", "Gun Game"),
            game("Smash Heroes", Items.CAKE, "super_smash_solo_normal", "Solo", "super_smash_teams_normal", "Teams", "super_smash_2v2_normal", "2v2",
                    "super_smash_1v1_normal", "1v1", "super_smash_friends_normal", "Friends"),
            game("Warlords", Items.STONE_AXE, "warlords_ctf_mini", "Capture the Flag", "warlords_domination", "Domination",
                    "warlords_team_deathmatch", "Team Deathmatch"),
            game("Classic Games", Blocks.JUKEBOX, "quake_solo", "Quakecraft", "quake_teams", "Quakecraft Teams", "walls", "The Walls", "paintball", "Paintball",
                    "vampirez", "VampireZ", "tkr", "Turbo Kart Racers", "arena_1v1", "Arena Brawl 1v1", "arena_2v2", "Arena Brawl 2v2", "arena_4v4", "Arena Brawl 4v4"));

    private PlayList() {
    }

    private static Game game(String name, Block icon, String... modes) {
        return game(name, new ItemStack(icon), modes);
    }

    private static Game game(String name, Item icon, String... modes) {
        return game(name, new ItemStack(icon), modes);
    }

    private static Game game(String name, ItemStack icon, String... modes) {
        List<Mode> list = new ArrayList<>();
        for (int i = 0; i < modes.length; i += 2) {
            Mode mode = new Mode(modes[i], modes[i + 1], name);
            list.add(mode);
            BY_ID.put(mode.id, mode);
        }
        return new Game(name, icon, List.copyOf(list));
    }

    /** Null for one that isn't here any more. */
    static Mode byId(String id) {
        return BY_ID.get(id);
    }
}
