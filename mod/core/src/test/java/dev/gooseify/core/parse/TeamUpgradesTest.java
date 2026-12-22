package dev.gooseify.core.parse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.gooseify.core.parse.TeamUpgrades.Kind;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TeamUpgradesTest {
    private final TeamUpgrades team = new TeamUpgrades();

    private TeamUpgrades.View after(String... lines) {
        for (String line : lines) team.onLine(line);
        return team.view();
    }

    @Test
    void followsUpgradesAndTiers() {
        after("Goose purchased Sharpened Swords", "Al purchased Reinforced Armor I", "Goose purchased Reinforced Armor III", "Al purchased Maniac Miner II",
                "Al purchased Golden Forge", "Goose purchased Heal Pool", "Goose purchased Cushioned Boots I", "Al purchased Dragon Buff");
        assertEquals(Map.of(Kind.SHARPNESS, 1, Kind.PROTECTION, 3, Kind.HASTE, 2, Kind.FORGE, 2, Kind.HEAL_POOL, 1, Kind.BOOTS, 1, Kind.DRAGON, 1), team.view().tiers());
    }

    @Test
    void ignoresThingsBoughtForOneself() {
        assertTrue(after("You purchased Wool", "You purchased Iron Sword", "Goose: Al purchased Heal Pool", "Goose purchased a rank", "Goose disconnected.").isEmpty());
    }

    @Test
    void queuesTrapsAndSetsThemOff() {
        assertEquals(List.of("It's a Trap!", "Alarm", "Miner Fatigue"), after("Goose purchased It's a trap!", "Al purchased Alarm Trap", "Goose purchased Miner Fatigue Trap").traps());
        assertEquals(3, after("Goose purchased Counter-Offensive Trap").traps().size());
        after("Goose: Removed Alarm Trap from the queue!");
        assertEquals(3, team.view().traps().size());
        team.trapWentOff("your alarm trap was set off!");
        assertEquals(List.of("It's a Trap!", "Miner Fatigue"), team.view().traps());
        team.trapWentOff("trap triggered!");
        assertEquals(List.of("Miner Fatigue"), team.view().traps());
        team.trapWentOff("trap triggered!");
        team.trapWentOff("trap triggered!");
        assertTrue(team.view().isEmpty());
    }

    @Test
    void takesTrapsOutOfTheQueue() {
        assertEquals(List.of("Alarm"), after("Al purchased Alarm Trap", "Al purchased Miner Fatigue Trap", "Removed Miner Fatigue Trap from the queue!").traps());
    }
}
