package dev.gooseify.client.ui;

/** One entry in the menu's sidebar. */
public interface Page {
    String title();

    char icon();

    /** Whether the sidebar has it now. */
    default boolean shown() {
        return true;
    }

    /** Draws into this rectangle, which has its margins already taken off. */
    void draw(Ui ui, float x, float y, float w, float h);
}
