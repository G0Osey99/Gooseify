package dev.gooseify.client.ui;

/** One entry in the menu's sidebar. */
public interface Page {
    String title();

    char icon();

    /** Draws into this rectangle, which has its margins already taken off. */
    void draw(Ui ui, float x, float y, float w, float h);
}
