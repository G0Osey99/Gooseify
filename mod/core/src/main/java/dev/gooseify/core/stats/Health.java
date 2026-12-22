package dev.gooseify.core.stats;

/**
 * How a service is doing, from its last answer. answeredAgoSeconds: since it last worked, -1 if it hasn't.
 * error: what it said (TROUBLE, REFUSED). Levels are in order: later ones need more attention.
 */
public record Health(Level level, int answeredAgoSeconds, String error) {
    public enum Level { OFF, WORKING, CHECKING, TROUBLE, REFUSED }

    public static final Health OFF = new Health(Level.OFF, -1, "");
}
