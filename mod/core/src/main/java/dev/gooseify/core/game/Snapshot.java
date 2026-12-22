package dev.gooseify.core.game;

import dev.gooseify.core.data.Quests;
import dev.gooseify.core.data.SessionView;
import dev.gooseify.core.parse.Generators;
import dev.gooseify.core.parse.LiveGame;
import dev.gooseify.core.parse.Place;
import dev.gooseify.core.parse.Sidebar;
import dev.gooseify.core.parse.TeamUpgrades;
import dev.gooseify.core.stats.Health;
import dev.gooseify.core.stats.Playing;
import dev.gooseify.core.stats.TagServices;
import java.util.List;

/**
 * Everything to draw, rebuilt each tick and never changed. players: in /who or tab order; sort with {@link Rows}.
 * map: its name, "" unknown. buildLimit: the first height you can't build at, 0 outside a game or unknown.
 * event: the next one ("Emerald II"), "" unknown; eventIn, gameTime: seconds, -1 unknown.
 */
public record Snapshot(Place place, Playing playing, String server, List<LobbyRow> players, List<Rows.Team> teams,
        Rows.Summary summary, List<PartyJoin> parties, List<Sidebar.Team> beds, String event, int eventIn, int gameTime,
        Generators.Generator diamond, Generators.Generator emerald, LiveGame.Tally tally, String map, int buildLimit,
        TeamUpgrades.View upgrades, SessionView session,
        Quests.View quests, Health hypixel, List<TagServices.Status> services, boolean keyMissing, boolean keyRefused,
        boolean notesUnsaved) {}
