package dev.gooseify.core;

/** Kinds of corner notification, each with its own switch. */
public enum NoticeKind {
    PARTY("Parties joining your lobby"),
    TAGGED("Tagged players in your lobby"),
    BED("Your bed destroyed"),
    TRAP("Traps (yours set off, or you walked into one)"),
    POTION("Your potions running out"),
    INVITE("Party invites"),
    OTHER_BED("Other teams' beds destroyed"),
    ITEM("Low arrows and Magic Milk");

    private final String title;

    NoticeKind(String title) {
        this.title = title;
    }

    public String title() {
        return title;
    }
}
