package dev.gooseify.core.data;

import dev.gooseify.core.stats.GameMode;

/**
 * Someone you've played with. uuid: "" if it isn't known. games counts the current one. first, last: unix seconds.
 * mode: the last game's.
 */
public record Encounter(String name, String uuid, int games, long first, long last, String server, GameMode mode) {}
