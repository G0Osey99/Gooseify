package dev.gooseify.core.game;

/** Players who joined the pregame lobby in the same tick. lobbyCount, lobbyMax: the "(n/m)" after the last of them. */
public record PartyJoin(int size, int lobbyCount, int lobbyMax, boolean includesYou) {}
