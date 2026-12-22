package dev.gooseify.core.stats;

/**
 * A blacklist entry from a service, or your own note (source "You"). color: 0xRRGGBB. verified: Xadia public reports
 * start unverified. info: not a warning (a safelist mark, a region). legendBadge, legendText: for a legend, when the
 * badge or label differs per player; "" means the badge or label itself.
 */
public record Tag(String source, String shortText, String label, String reason, int color, boolean verified, boolean info,
        String legendBadge, String legendText) {
    public static Tag of(String source, String shortText, String label, String reason, int color) {
        return new Tag(source, shortText, label, reason, color, true, false, "", "");
    }
}
