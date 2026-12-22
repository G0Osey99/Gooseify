package dev.gooseify.core;

/** Something the game side has to do. Drain them with {@link GooseifyCore#effects()}. */
public sealed interface Effect {
    /** Show in the player's own chat only (section-sign colour codes). */
    record Print(String text) implements Effect {}

    /** Send to the server as if typed. Already limited to one a second. */
    record Send(String message) implements Effect {}

    /** A corner notification. color: 0xRRGGBB. */
    record Notify(NoticeKind kind, String title, String body, int color) implements Effect {}
}
