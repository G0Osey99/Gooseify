package dev.gooseify.core.game;

import dev.gooseify.core.stats.PlayerStats;
import dev.gooseify.core.stats.Playing;
import java.util.Comparator;
import java.util.List;

/** Keeps rows from jumping about while stats are still arriving: re-sorted at most every 2 s. Not thread-safe. */
public final class SteadyOrder {
    private static final long HOLD_MS = 2000;
    private List<String> names = List.of();
    private Rows.Order order;
    private Playing playing;
    private long sortedAt;

    public List<LobbyRow> sort(List<LobbyRow> rows, Rows.Order by, Playing now, long millis) {
        boolean loading = rows.stream().anyMatch(r -> r.stats().state() == PlayerStats.State.PENDING && r.stats().requested());
        boolean same = by == order && playing != null && now.mode() == playing.mode() && now.duel() == playing.duel();
        boolean anyKnown = rows.stream().anyMatch(r -> names.contains(r.name()));
        List<LobbyRow> out = Rows.sort(rows, by, now);
        if (same && loading && anyKnown && millis - sortedAt < HOLD_MS) {
            out = out.stream().sorted(Comparator.comparingInt((LobbyRow r) -> {
                int at = names.indexOf(r.name());
                return at < 0 ? names.size() : at;
            })).toList();
        } else {
            sortedAt = millis;
        }
        order = by;
        playing = now;
        names = out.stream().map(LobbyRow::name).toList();
        return out;
    }
}
