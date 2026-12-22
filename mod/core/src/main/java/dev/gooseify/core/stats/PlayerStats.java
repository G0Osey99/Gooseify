package dev.gooseify.core.stats;

import java.util.List;

/**
 * A player's figures in every mode. Immutable. tabUuid: the tab list's UUID when they were looked up, or "".
 * serviceDown: the error is the service's, not about this player. requested false: nobody has asked for them.
 * fetchedAt: unix seconds of the Hypixel lookup, 0 while pending.
 */
public record PlayerStats(String name, String uuid, String tabUuid, State state, String error, boolean serviceDown,
        boolean requested, double stars, BedwarsRecord overall, List<BedwarsRecord> modes, SkyWars sky, Duels duels,
        Extras extras, TagState tagState, long fetchedAt) {

    public enum State { PENDING, OK, NICKED, NO_KEY, ERROR }

    /** What other services add. -1: unknown. */
    public record Extras(int monthlyFinals, int monthlyFinalDeaths, int pingAvg, int pingMin, int pingMax, String pingDay,
            boolean winstreakFromBordic, boolean winstreakApprox) {
        public static final Extras NONE = new Extras(-1, -1, -1, -1, -1, "", false, false);
    }

    /**
     * pending, failed: tag services (a bit each) still to answer, and ones that couldn't; with either set, "no tags"
     * doesn't mean clean. extrasFailed: the same for services that give figures.
     */
    public record TagState(List<Tag> tags, int pending, int failed, int extrasFailed) {
        public static final TagState NONE = new TagState(List.of(), 0, 0, 0);

        public TagState {
            tags = List.copyOf(tags);
        }
    }

    public static PlayerStats blank(String name, State state) {
        return new PlayerStats(name, "", "", state, "", false, true, 0, BedwarsRecord.NONE, Bedwars.NO_MODES, SkyWars.NONE,
                Duels.NONE, Extras.NONE, TagState.NONE, 0);
    }

    public List<Tag> tags() { return tagState.tags(); }
    public boolean resolved() { return state == State.OK || state == State.NICKED; }

    /** Bed Wars' figures for the size being played, or the overall ones. */
    public BedwarsRecord bed(Playing p) {
        return p.bedwars() > 0 && p.bedwars() < Bedwars.MODES ? modes.get(p.bedwars()) : overall;
    }

    public double fkdr() { return overall.fkdr(); }
    public boolean hasMonthly() { return extras.monthlyFinals() >= 0 && extras.monthlyFinalDeaths() >= 0; }
    public double mfkdr() { return Ratios.of(extras.monthlyFinals(), extras.monthlyFinalDeaths()); }

    /** The figure that says most in a mode (its {@link GameMode#ratioName}). */
    public double ratio(Playing p) {
        return switch (p.mode()) {
            case SKYWARS -> sky.all().kdr();
            case DUELS -> duels.of(p.duel()).wlr();
            case BEDWARS -> bed(p).fkdr();
        };
    }

    /** Stars, or wins in Duels. */
    public double experience(Playing p) {
        return switch (p.mode()) {
            case SKYWARS -> sky.stars();
            case DUELS -> duels.of(p.duel()).wins();
            case BEDWARS -> stars;
        };
    }

    /** The level in Hypixel's own colours. Not for Duels, which has none. */
    public String levelText(GameMode mode) {
        return mode == GameMode.SKYWARS ? sky.levelText() : Bedwars.levelText((int) stars);
    }

    PlayerStats withOutcome(State next, String why, boolean down) {
        return new PlayerStats(name, uuid, tabUuid, next, why, down, requested, stars, overall, modes, sky, duels, extras,
                tagState, fetchedAt);
    }

    PlayerStats withIdentity(String account, String tab, long at) {
        return new PlayerStats(name, account, tab, state, error, serviceDown, requested, stars, overall, modes, sky, duels,
                extras, tagState, at);
    }

    PlayerStats withOverall(BedwarsRecord record, Extras added) {
        return new PlayerStats(name, uuid, tabUuid, state, error, serviceDown, requested, stars, record, modes, sky, duels,
                added, tagState, fetchedAt);
    }

    PlayerStats withExtras(Extras added) { return withOverall(overall, added); }

    PlayerStats withTagState(TagState next) {
        return new PlayerStats(name, uuid, tabUuid, state, error, serviceDown, requested, stars, overall, modes, sky, duels,
                extras, next, fetchedAt);
    }

    /** With this tag ahead of the others. */
    public PlayerStats withFirstTag(Tag tag) {
        var tags = new java.util.ArrayList<Tag>();
        tags.add(tag);
        tags.addAll(tags());
        return withTagState(new TagState(tags, tagState.pending(), tagState.failed(), tagState.extrasFailed()));
    }

    PlayerStats unrequested() {
        return new PlayerStats(name, uuid, tabUuid, state, error, serviceDown, false, stars, overall, modes, sky, duels,
                extras, tagState, fetchedAt);
    }
}
