package dev.gooseify.core.game;

/**
 * One line of the game's tab list. uuid: with or without dashes, "" if unknown. formatted: the team-formatted name
 * (prefix + name + suffix) with colour codes. ping: milliseconds.
 */
public record TabEntry(String name, String uuid, String formatted, int ping) {}
