package dev.gooseify.dev;

import java.util.ArrayList;
import java.util.List;

/** Every word our own screens show and where, so a script can press what it says instead of a place that moves. */
public final class Labels {
    private record Label(String text, float x, float y) {
    }

    private static List<Label> shown = List.of(), drawing = new ArrayList<>();

    private Labels() {
    }

    public static void drawn(String text, float x, float y) {
        drawing.add(new Label(text.replaceAll("\u00a7.", ""), x, y));
    }

    static void frame() {
        shown = drawing;
        drawing = new ArrayList<>();
    }

    /** In pixels. The one drawn last, which is on top. Null if it can't be seen. */
    static float[] find(String text) {
        for (Label each : shown.reversed()) if (each.text.equals(text)) return new float[]{each.x + 4, each.y};
        for (Label each : shown.reversed()) if (each.text.startsWith(text)) return new float[]{each.x + 4, each.y};
        return null;
    }
}
