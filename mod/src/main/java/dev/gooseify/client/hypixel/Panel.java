package dev.gooseify.client.hypixel;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.HudStyle;

import java.util.ArrayList;
import java.util.List;

/** What a stats HUD says: a heading, lines, and tables whose columns line up. Built when something changes, drawn every frame. */
final class Panel {
    private static final float PAD = 11, LINE = 18, HEAD = 22, GAP = 14;

    static final class Row {
        final Runs[] cells;
        float alpha = 1;
        /** A bar in the left margin, for a team. */
        int stripe;

        Row(Runs... cells) {
            this.cells = cells;
        }
    }

    static final class Grid {
        final boolean[] right;
        final float rowHeight;
        final boolean striped;
        final List<Row> rows = new ArrayList<>();
        private float[] widths;

        Grid(float rowHeight, boolean striped, boolean... right) {
            this.right = right;
            this.rowHeight = rowHeight;
            this.striped = striped;
        }

        Row row(Runs... cells) {
            Row row = new Row(cells);
            rows.add(row);
            return row;
        }

        /** Figures in the last column end at the panel's edge, however wide its heading made it. */
        private void spread(float width) {
            if (!right[right.length - 1]) return;
            float total = -GAP;
            for (float w : widths) total += w + GAP;
            widths[0] += Math.max(0, width - total);
        }
    }

    private char icon;
    private String title, detail;
    private final List<Object> parts = new ArrayList<>();  // Runs and Grids, from the top
    float width, height;

    void header(char icon, String title, String detail) {
        this.icon = icon;
        this.title = title;
        this.detail = detail;
    }

    Runs line() {
        Runs line = new Runs();
        parts.add(line);
        return line;
    }

    Grid grid(Grid grid) {
        parts.add(grid);
        return grid;
    }

    void measure(Canvas c, HudStyle style) {
        float w = 22 + c.width(title, Runs.SIZE, Weight.STRONG) + (detail.isEmpty() ? 0 : 8 + c.width(detail, 12, style.weight()));
        float h = HEAD;
        for (Object part : parts) {
            if (part instanceof Runs line) {
                w = Math.max(w, line.width(c, style));
                h += LINE;
            } else if (part instanceof Grid grid) {
                w = Math.max(w, measure(c, style, grid));
                h += grid.rows.size() * grid.rowHeight;
            }
        }
        for (Object part : parts) if (part instanceof Grid grid) grid.spread(w);
        width = w + PAD * 2;
        height = h + PAD * 2 - 6;
    }

    private static float measure(Canvas c, HudStyle style, Grid grid) {
        grid.widths = new float[grid.right.length];
        for (Row row : grid.rows) {
            for (int i = 0; i < row.cells.length; i++) {
                if (row.cells[i] != null && !row.cells[i].loose) grid.widths[i] = Math.max(grid.widths[i], row.cells[i].width(c, style));
            }
        }
        float total = -GAP;
        for (float w : grid.widths) total += w + GAP;
        return total;
    }

    void draw(Canvas c, HudStyle style) {
        style.panel(c, 0, 0, width, height);
        float y = PAD + 5;
        c.icon(icon, PAD + 7, y, 14, style.label.argb());
        float x = PAD + 22;
        x += style.write(c, title, x, y, Runs.SIZE, Weight.STRONG, style.text.argb());
        if (!detail.isEmpty()) style.write(c, detail, x + 8, y, 12, style.label.argb());
        y += HEAD - 5 + LINE / 2 - 6;
        for (Object part : parts) {
            if (part instanceof Runs line) {
                line.draw(c, style, PAD, y);
                y += LINE;
            } else if (part instanceof Grid grid) {
                y -= LINE / 2;
                draw(c, style, grid, y);
                y += grid.rows.size() * grid.rowHeight + LINE / 2;
            }
        }
    }

    private void draw(Canvas c, HudStyle style, Grid grid, float y) {
        for (int r = 0; r < grid.rows.size(); r++) {
            Row row = grid.rows.get(r);
            float mid = y + grid.rowHeight / 2, x = PAD;
            if (grid.striped && r % 2 == 0 && r > 0) c.rect(PAD - 4, y, width - PAD * 2 + 8, grid.rowHeight, 3, Theme.ROW_STRIPE);
            c.push(0, 0, 1, row.alpha);
            if (row.stripe != 0) c.rect(3, mid - 7, 3, 14, 1.5f, row.stripe);
            for (int i = 0; i < row.cells.length; i++) {
                Runs cell = row.cells[i];
                if (cell != null) cell.draw(c, style, grid.right[i] && !cell.loose ? x + grid.widths[i] - cell.width(c, style) : x, mid);
                x += grid.widths[i] + GAP;
            }
            c.pop();
            y += grid.rowHeight;
        }
    }
}
