package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hud.HudStyle;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.hud.Spots;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.ItemIcon;
import dev.gooseify.core.parse.TeamUpgrades;
import dev.gooseify.core.parse.TeamUpgrades.Kind;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** What the player's team has bought, with the pictures the upgrades shop uses. */
final class Upgrades extends HudModule {
    private record Line(ItemStack icon, String text, boolean trap) {
    }

    private static final String[] NUMERALS = {"", "I", "II", "III", "IV"};
    private static final TeamUpgrades.View SAMPLE = new TeamUpgrades.View(
            new EnumMap<>(Map.of(Kind.SHARPNESS, 1, Kind.PROTECTION, 2, Kind.HASTE, 1, Kind.FORGE, 2)), List.of("Alarm", "Miner Fatigue"));
    private static final float ICON = 16, ROW = 18, PAD = 6, GAP = 5, SIZE = 12;

    private final Toggle upgrades = toggle("upgrades", "Team upgrades", true);
    private final Toggle traps = toggle("traps", "Traps waiting", true).about("The next one to go off comes first");

    private Map<Kind, ItemStack> icons;
    private ItemStack trap;
    private TeamUpgrades.View from;
    private int settings;
    private List<Line> lines = List.of();

    Upgrades() {
        super("upgrades", "Team upgrades", "What your team has bought", Icons.TRENDING_UP, Category.HYPIXEL, true, Spots.upgrades());
        keywords("bed wars sharpness protection haste forge trap heal pool");
        styled();
    }

    private void icons() {
        icons = new EnumMap<>(Map.of(Kind.SHARPNESS, new ItemStack(Items.IRON_SWORD), Kind.PROTECTION, new ItemStack(Items.IRON_CHESTPLATE),
                Kind.HASTE, new ItemStack(Items.GOLDEN_PICKAXE), Kind.FORGE, new ItemStack(Blocks.FURNACE), Kind.HEAL_POOL, new ItemStack(Blocks.BEACON),
                Kind.BOOTS, new ItemStack(Items.DIAMOND_BOOTS), Kind.DRAGON, new ItemStack(Blocks.DRAGON_EGG)));
        trap = new ItemStack(Blocks.TRIPWIRE_HOOK);
    }

    private static String text(Kind kind, int tier) {
        String numeral = NUMERALS[Math.clamp(tier, 0, 4)];
        return switch (kind) {
            case SHARPNESS -> "Sharpness";
            case PROTECTION -> "Prot " + numeral;
            case HASTE -> "Haste " + numeral;
            case FORGE -> "Forge " + numeral;
            case HEAL_POOL -> "Heal Pool";
            case BOOTS -> "Boots " + numeral;
            case DRAGON -> "Dragons";
        };
    }

    private List<Line> lines(TeamUpgrades.View now) {
        if (icons == null) icons();
        List<Line> next = new ArrayList<>();
        if (upgrades.on()) now.tiers().forEach((kind, tier) -> next.add(new Line(icons.get(kind), text(kind, tier), false)));
        if (traps.on()) for (String name : now.traps()) next.add(new Line(trap, name.replace(" Fatigue", "").replace("-Offensive", ""), true));
        return next;
    }

    @Override
    public boolean layout(Canvas c, boolean sample) {
        if (!sample && !StatsEngine.inBedWars()) return false;
        TeamUpgrades.View now = sample ? SAMPLE : StatsEngine.snapshot().upgrades();
        if (now != from || settings != dev.gooseify.client.config.Config.changes()) {
            from = now;
            settings = dev.gooseify.client.config.Config.changes();
            lines = lines(now);
        }
        if (lines.isEmpty()) return false;
        float widest = 0;
        for (Line line : lines) widest = Math.max(widest, c.width(line.text, SIZE, style().weight()));
        width = PAD + ICON + GAP + widest + PAD;
        height = lines.size() * ROW + 6;
        return true;
    }

    @Override
    public void draw(Canvas c, boolean sample) {
        HudStyle style = style();
        style.panel(c, 0, 0, width, height);
        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            float y = 3 + ROW * i;
            ItemIcon.draw(c, line.icon, PAD, y + (ROW - ICON) / 2, ICON);
            style.write(c, line.text, PAD + ICON + GAP, y + ROW / 2, SIZE, line.trap ? style.label.argb() : style.text.argb());
        }
    }
}
