package dev.gooseify.core;

import java.util.EnumSet;
import java.util.Set;

/**
 * What the player chose. The game side supplies it; this module never writes it (API keys included) anywhere.
 * Build one with {@link #builder()} and hand out the same instance until something changes.
 * keysSaved: add one each time the player saves keys, so a refused key is tried again even if unchanged.
 */
public record Settings(
        String hypixelKey, String urchinKey, String xadiaKey, String watcherKey, String bordicKey, int keysSaved,
        boolean urchinMonthly, boolean xadiaVerifiedOnly, boolean bordicWinstreak,
        boolean autoGg, String ggText, boolean autoGl, String glText,
        boolean autoRequeue, boolean requeueOnElimination, double requeueDelaySeconds,
        boolean sessionStats, boolean chatTags, boolean chatTagsInHubs, boolean bedwarsModeStats,
        boolean inviteStats, double inviteMinFkdr, double inviteMinStars, boolean mentionStats, boolean duelCard,
        boolean notifications, Set<NoticeKind> notices,
        Steps fkdrSteps, Steps kdrSteps, Steps wlrSteps) {

    /** Where a ratio's colour changes, low to high. */
    public record Steps(double grey, double white, double yellow, double gold) {}

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private String hypixelKey = "", urchinKey = "", xadiaKey = "", watcherKey = "", bordicKey = "";
        private int keysSaved;
        private boolean urchinMonthly = true, xadiaVerifiedOnly, bordicWinstreak;
        private boolean autoGg, autoGl, autoRequeue, requeueOnElimination;
        private String ggText = "gg", glText = "glhf";
        private double requeueDelaySeconds = 3;
        private boolean sessionStats = true, chatTags = true, chatTagsInHubs, bedwarsModeStats;
        private boolean inviteStats = true, mentionStats, duelCard, notifications = true;
        private double inviteMinFkdr, inviteMinStars;
        private Set<NoticeKind> notices = EnumSet.complementOf(EnumSet.of(NoticeKind.OTHER_BED, NoticeKind.ITEM));
        private Steps fkdrSteps = new Steps(1, 3, 5, 10), kdrSteps = new Steps(1, 2, 3, 5), wlrSteps = new Steps(1, 2, 3, 5);

        public Builder hypixelKey(String v) { hypixelKey = clean(v); return this; }
        public Builder urchinKey(String v) { urchinKey = clean(v); return this; }
        public Builder xadiaKey(String v) { xadiaKey = clean(v); return this; }
        public Builder watcherKey(String v) { watcherKey = clean(v); return this; }
        public Builder bordicKey(String v) { bordicKey = clean(v); return this; }
        public Builder keysSaved(int v) { keysSaved = v; return this; }
        public Builder urchinMonthly(boolean v) { urchinMonthly = v; return this; }
        public Builder xadiaVerifiedOnly(boolean v) { xadiaVerifiedOnly = v; return this; }
        public Builder bordicWinstreak(boolean v) { bordicWinstreak = v; return this; }
        public Builder autoGg(boolean v) { autoGg = v; return this; }
        public Builder ggText(String v) { ggText = v; return this; }
        public Builder autoGl(boolean v) { autoGl = v; return this; }
        public Builder glText(String v) { glText = v; return this; }
        public Builder autoRequeue(boolean v) { autoRequeue = v; return this; }
        public Builder requeueOnElimination(boolean v) { requeueOnElimination = v; return this; }
        public Builder requeueDelaySeconds(double v) { requeueDelaySeconds = v; return this; }
        public Builder sessionStats(boolean v) { sessionStats = v; return this; }
        public Builder chatTags(boolean v) { chatTags = v; return this; }
        public Builder chatTagsInHubs(boolean v) { chatTagsInHubs = v; return this; }
        public Builder bedwarsModeStats(boolean v) { bedwarsModeStats = v; return this; }
        public Builder inviteStats(boolean v) { inviteStats = v; return this; }
        public Builder inviteMinFkdr(double v) { inviteMinFkdr = v; return this; }
        public Builder inviteMinStars(double v) { inviteMinStars = v; return this; }
        public Builder mentionStats(boolean v) { mentionStats = v; return this; }
        public Builder duelCard(boolean v) { duelCard = v; return this; }
        public Builder notifications(boolean v) { notifications = v; return this; }
        public Builder notices(Set<NoticeKind> v) { notices = v; return this; }
        public Builder fkdrSteps(Steps v) { fkdrSteps = v; return this; }
        public Builder kdrSteps(Steps v) { kdrSteps = v; return this; }
        public Builder wlrSteps(Steps v) { wlrSteps = v; return this; }

        public Settings build() {
            return new Settings(hypixelKey, urchinKey, xadiaKey, watcherKey, bordicKey, keysSaved, urchinMonthly,
                    xadiaVerifiedOnly, bordicWinstreak, autoGg, ggText, autoGl, glText, autoRequeue, requeueOnElimination,
                    requeueDelaySeconds, sessionStats, chatTags, chatTagsInHubs, bedwarsModeStats, inviteStats,
                    inviteMinFkdr, inviteMinStars, mentionStats, duelCard, notifications, Set.copyOf(notices),
                    fkdrSteps, kdrSteps, wlrSteps);
        }

        // Without the spaces, line ends and quotes that come along when a key is copied.
        private static String clean(String key) {
            return key == null ? "" : dev.gooseify.core.util.Text.trimKey(key);
        }
    }

    /** Never prints keys. */
    @Override
    public String toString() {
        return "Settings[keys hidden]";
    }
}
