package dev.gooseify.client.ui;

/** The part of something long that a line shows. All in milliseconds. */
final class Span {
    /** It never shows less than this. */
    static final int LEAST = 5000;

    final int length;
    private double from, shown;

    Span(int length) {
        this.length = length;
        shown = length;
    }

    double from() {
        return from;
    }

    double shown() {
        return shown;
    }

    boolean isAll() {
        return shown >= length;
    }

    /** How far along the line a time is. Below 0 or above 1 it isn't on it. */
    float of(double time) {
        return (float) ((time - from) / shown);
    }

    /** What time it is this far along the line. */
    double at(float part) {
        return Math.clamp(from + part * shown, 0, length);
    }

    boolean has(double time) {
        return time >= from && time <= from + shown;
    }

    /** Shows less, or more below 0. The time at this part of the line stays where it is. */
    void zoom(float part, float notches) {
        double keep = from + part * shown;
        shown = Math.clamp(shown * Math.pow(0.75, notches), Math.min(LEAST, length), length);
        from = Math.clamp(keep - part * shown, 0, length - shown);
    }

    void move(double by) {
        from = Math.clamp(from + by, 0, length - shown);
    }

    /** Turns the page to this time, if it isn't on this one. */
    void follow(double time) {
        if (!has(time)) from = Math.clamp(time - shown * 0.05, 0, length - shown);
    }
}
