package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.module.hud.Spots;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Text;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.ui.Menu;
import dev.gooseify.client.ui.Notices;
import dev.gooseify.core.NoticeKind;
import dev.gooseify.core.Settings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.entity.living.effect.StatusEffect;
import net.minecraft.entity.living.effect.StatusEffectInstance;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Everything for Hypixel. What each of them shows comes from the stats engine. */
public final class HypixelMods {
    /** Whether anyone is looked up at all. */
    static final class Stats extends Module {
        final Toggle modeFigures = toggle("mode-figures", "Stats for this size of game", false).about("Doubles stats in a Doubles game, instead of all of Bed Wars");
        final Toggle monthly = toggle("urchin-monthly", "Monthly FKDR", true).group("Tag services").about("From Urchin, for the MFKDR column");
        final Toggle verified = toggle("xadia-verified", "Only verified Xadia reports", false).group("Tag services");
        final Toggle bordic = toggle("bordic-figures", "Ping and hidden winstreaks", false).group("Tag services").about("From Bordic, which needs its key");

        Stats() {
            super("stats", "Player stats", "Looks up who you play with", Icons.CHART_NO_AXES_COLUMN, Category.HYPIXEL, true);
            keywords("fkdr api key hypixel lookup urchin xadia watcher bordic");
        }
    }

    static final class Chat extends Module {
        final Toggle tags = toggle("tags", "Ratio before names", true).about("A coloured [FKDR] in front of each player's line. Point at it for more");
        final Toggle hubs = toggle("hubs", "In hubs too", false).when(tags::on).about("Uses up lookups, so your next lobby can load slower");
        final Toggle mentions = toggle("mentions", "When someone says your name", false).about("Shows their stats, at most once every 5 minutes for each player");
        final Toggle duel = toggle("duel", "Duel opponent", false).about("Shows their stats when a 1v1 starts");
        final Toggle invites = toggle("invites", "Who invited you", true).group("Party invites").about("Shows stats with each party invite");
        final Slider minFkdr = slider("min-fkdr", "Lowest FKDR", 0, 0, 20, 0.5).group("Party invites").when(invites::on);
        final Slider minStars = slider("min-stars", "Lowest stars", 0, 0, 1000, 25).group("Party invites").when(invites::on);

        Chat() {
            super("chat-stats", "Stats in chat", "Ratios, and /gs to look up", Icons.MESSAGE_SQUARE, Category.HYPIXEL, true);
            keywords("chat tag invite mention lookup gs");
        }
    }

    /** Where every notice shows, not only the ones it switches. */
    public static final class Alerts extends HudModule {
        private static final int[] POTIONS = {StatusEffect.SPEED.id, StatusEffect.STRENGTH.id, StatusEffect.JUMP_BOOST.id, StatusEffect.INVISIBILITY.id};
        private static final int WARN_TICKS = 100, FEW_ARROWS = 5;

        private final Map<NoticeKind, Toggle> kinds = new EnumMap<>(NoticeKind.class);
        private final Map<Integer, Integer> left = new HashMap<>();
        private int arrows;

        Alerts() {
            super("alerts", "Alerts", "Beds, traps, tagged players", Icons.BELL, Category.HYPIXEL, true, Spots.alerts());
            keywords("notification bed trap cheater sniper party");
            kind(NoticeKind.TAGGED, "Tagged players in your lobby", true);
            kind(NoticeKind.PARTY, "Parties joining your lobby", true);
            kind(NoticeKind.INVITE, "Party invites", true);
            kind(NoticeKind.BED, "Your bed destroyed", true);
            kind(NoticeKind.OTHER_BED, "Other beds destroyed", false);
            kind(NoticeKind.TRAP, "Traps set off", true);
            kind(NoticeKind.POTION, "Potions about to end", true).about("5 seconds before Speed, Strength, Jump Boost or Invisibility ends");
            kind(NoticeKind.ITEM, "Low on arrows", false).about("At 5 left and at none, while you carry a bow");
        }

        private Toggle kind(NoticeKind kind, String name, boolean on) {
            Toggle toggle = toggle(kind.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-'), name, on);
            kinds.put(kind, toggle);
            return toggle;
        }

        /** Only for the HUD editor and the preview: the real ones go above everything, screens included. */
        @Override
        public boolean layout(Canvas c, boolean sample) {
            width = Notices.WIDTH;
            height = Notices.HEIGHT;
            return sample;
        }

        @Override
        public void draw(Canvas c, boolean sample) {
            Notices.drawSample(c);
        }

        Set<NoticeKind> chosen() {
            return kinds.entrySet().stream().filter(e -> e.getValue().on()).map(Map.Entry::getKey).collect(Collectors.toSet());
        }

        @Override
        public void tick() {
            if (!StatsEngine.inBedWars()) {
                left.clear();
                arrows = 0;
                return;
            }
            if (kinds.get(NoticeKind.POTION).on()) potions();
            if (kinds.get(NoticeKind.ITEM).on()) arrows();
        }

        private void potions() {
            for (int id : POTIONS) {
                StatusEffectInstance effect = mc.player.getEffectInstance(StatusEffect.BY_ID[id]);
                int now = effect == null ? 0 : effect.getDuration();
                int before = left.getOrDefault(id, 0);
                left.put(id, now);
                if (before > WARN_TICKS && now <= WARN_TICKS && now > 0) {
                    String name = I18n.translate(effect.getName());
                    Notices.show(Icons.HOURGLASS, Theme.CAUTION, name + " is ending", "5 seconds left");
                }
            }
        }

        private void arrows() {
            int now = 0;
            boolean bow = false;
            for (ItemStack stack : mc.player.inventory.items) {
                Item item = stack == null ? null : stack.getItem();
                if (item == Items.ARROW) now += stack.size;
                bow |= item == Items.BOW;
            }
            boolean crossed = arrows > FEW_ARROWS && now <= FEW_ARROWS || arrows > 0 && now == 0;
            arrows = now;
            if (bow && crossed) {
                Notices.show(Icons.PACKAGE, Theme.CAUTION, now == 0 ? "Out of arrows" : now + " arrows left", "");
            }
        }
    }

    static final class AutoGg extends Module {
        final Text gg = text("text", "Message", "gg", 60);
        final Toggle greet = toggle("greet", "Say something at the start", false).group("At the start");
        final Text gl = text("greeting", "Message", "glhf", 60).group("At the start").when(greet::on);

        AutoGg() {
            super("auto-gg", "Auto GG", "Says gg when a game ends", Icons.SEND, Category.HYPIXEL, false);
            keywords("good game glhf automatic chat");
        }
    }

    static final class Requeue extends Module {
        final Slider delay = slider("delay", "Wait first", 3, 1, 10, 0.5).unit(" s").about("Opening the menu in that time cancels it");
        final Toggle onDeath = toggle("on-death", "When you're eliminated too", false).about("Leaves your team to finish without you");

        Requeue() {
            super("requeue", "Auto requeue", "Joins the next game", Icons.REPEAT, Category.HYPIXEL, false);
            keywords("play again automatic queue");
        }
    }

    public static final Module STATS = new Stats();
    static final PlayerTable TABLE = new PlayerTable();
    static final SessionHud SESSION = new SessionHud();
    static final GameHud GAME = new GameHud();
    static final Teammates TEAMMATES = new Teammates();
    static final KillFeed KILL_FEED = new KillFeed();
    public static final HeightLimit HEIGHT_LIMIT = new HeightLimit();
    static final Resources RESOURCES = new Resources();
    static final Upgrades UPGRADES = new Upgrades();
    static final QuestsHud QUESTS = new QuestsHud();
    static final Chat CHAT = new Chat();
    public static final Alerts ALERTS = new Alerts();
    public static final Quickplay QUICKPLAY = new Quickplay();
    static final AutoGg AUTO_GG = new AutoGg();
    static final Requeue REQUEUE = new Requeue();

    private HypixelMods() {
    }

    public static void register() {
        for (Module module : new Module[]{STATS, TABLE, SESSION, GAME, TEAMMATES, KILL_FEED, HEIGHT_LIMIT, RESOURCES, UPGRADES, QUESTS,
                CHAT, ALERTS, QUICKPLAY, AUTO_GG, REQUEUE}) Modules.add(module);
        Menu.addPage(QUICKPLAY.page());
        Menu.addPage(new StatsPage());
    }

    /** What the engine should do. playing: this run of the game has been on Hypixel, so your own stats are worth a lookup. */
    static Settings settings(boolean playing) {
        Stats stats = (Stats) STATS;
        return Settings.builder()
                .hypixelKey(ApiKeys.get(ApiKeys.Service.HYPIXEL)).urchinKey(ApiKeys.get(ApiKeys.Service.URCHIN))
                .xadiaKey(ApiKeys.get(ApiKeys.Service.XADIA)).watcherKey(ApiKeys.get(ApiKeys.Service.WATCHER))
                .bordicKey(ApiKeys.get(ApiKeys.Service.BORDIC))
                .urchinMonthly(stats.monthly.on()).xadiaVerifiedOnly(stats.verified.on()).bordicWinstreak(stats.bordic.on())
                .bedwarsModeStats(stats.modeFigures.on())
                .sessionStats(playing && STATS.isOn() && (SESSION.isOn() || QUESTS.isOn()))
                .chatTags(CHAT.isOn() && CHAT.tags.on()).chatTagsInHubs(CHAT.hubs.on())
                .mentionStats(CHAT.isOn() && CHAT.mentions.on()).duelCard(CHAT.isOn() && CHAT.duel.on())
                .inviteStats(CHAT.isOn() && CHAT.invites.on()).inviteMinFkdr(CHAT.minFkdr.get()).inviteMinStars(CHAT.minStars.get())
                .notifications(ALERTS.isOn()).notices(ALERTS.chosen())
                .autoGg(AUTO_GG.isOn()).ggText(AUTO_GG.gg.get()).autoGl(AUTO_GG.isOn() && AUTO_GG.greet.on()).glText(AUTO_GG.gl.get())
                .autoRequeue(REQUEUE.isOn()).requeueOnElimination(REQUEUE.onDeath.on()).requeueDelaySeconds(REQUEUE.delay.get())
                .build();
    }
}
