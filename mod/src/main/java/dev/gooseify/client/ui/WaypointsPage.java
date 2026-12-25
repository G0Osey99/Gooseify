package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.gfx.Fonts.Weight;
import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.module.pvp.PvpMods;
import dev.gooseify.client.module.pvp.Waypoint;
import dev.gooseify.client.module.pvp.Waypoints;
import net.minecraft.client.Minecraft;

import java.util.List;

/** The waypoints of the world the player is in. */
final class WaypointsPage implements Page {
    private static final float ROW = 58, SWATCH = 22;

    private Waypoint editing, deleting;
    private String name = "", x = "", y = "", z = "";

    @Override
    public String title() {
        return "Waypoints";
    }

    @Override
    public char icon() {
        return Icons.FLAG;
    }

    @Override
    public boolean shown() {
        return PvpMods.WAYPOINTS.isOn();
    }

    @Override
    public void draw(Ui ui, float left, float top, float w, float h) {
        Canvas c = ui.c;
        Waypoints mod = PvpMods.WAYPOINTS;
        List<Waypoint> points = mod.here();
        boolean inWorld = Minecraft.getInstance().world != null;
        c.text("Waypoints", left, top + 17, 20, Weight.STRONG, Theme.TEXT);
        c.text(!inWorld ? "Places to find again" : mod.keeps() ? "In this world" : "Hypixel moves you between worlds, so these last until you leave this one", left, top + 46, 13, Theme.SOFT);
        float addW = ui.buttonWidth("Add one here", Icons.PLUS), settingsW = ui.buttonWidth("Settings", Icons.SETTINGS);
        if (ui.button("waypoint-add", "Add one here", Icons.PLUS, left + w - addW, top, addW, 34, Ui.Style.ACCENT, inWorld && points.size() < Waypoint.MOST)) {
            Waypoint added = mod.addHere();
            if (added != null) edit(ui, added);
        }
        if (ui.button("waypoint-settings", "Settings", Icons.SETTINGS, left + w - addW - settingsW - 8, top, settingsW, 34, Ui.Style.PLAIN, true)) Menu.openAt(mod, null);

        float at = top + 70;
        if (points.isEmpty()) {
            c.centred("No waypoints here yet", left + w / 2, at + 80, 15, Weight.STRONG, Theme.TEXT);
            c.centred(inWorld ? "Add one, and it shows on your screen from anywhere in this world" : "Join a world to add one", left + w / 2, at + 104, 13, Weight.MEDIUM, Theme.SOFT);
            return;
        }
        float view = top + h + Menu.MARGIN - at, listH = points.size() * ROW;
        ui.beginScroll("waypoints", left, at, w + 14, view);
        c.rect(left, at, w, listH, 10, Theme.CARD);
        c.border(left, at, w, listH, 10, 1, Theme.HAIRLINE);
        // One of them can go while they're drawn.
        List<Waypoint> now = List.copyOf(points);
        for (int i = 0; i < now.size(); i++) if (c.showing(at + i * ROW, ROW)) row(ui, mod, now.get(i), "waypoint" + i, left, at + i * ROW, w, i > 0);
        ui.endScroll("waypoints", left, at, w + 14, view, listH + 24);
    }

    private void row(Ui ui, Waypoints mod, Waypoint point, String id, float left, float top, float w, boolean line) {
        Canvas c = ui.c;
        float mid = top + ROW / 2, right = left + w - 12;
        if (line) c.hairline(left + 14, top, w - 28, Theme.HAIRLINE);
        if (point == editing) {
            name = ui.field("waypoint-name", name, "Name", (char) 0, left + 14, mid - 15, 210, 30, Waypoint.NAME_LENGTH);
            x = ui.field("waypoint-x", x, "X", (char) 0, left + 232, mid - 15, 82, 30, 9);
            y = ui.field("waypoint-y", y, "Y", (char) 0, left + 322, mid - 15, 54, 30, 3);
            z = ui.field("waypoint-z", z, "Z", (char) 0, left + 384, mid - 15, 82, 30, 9);
            if (ui.button("waypoint+ok", "Save", right - 64, mid - 15, 64, 30, Ui.Style.ACCENT) || ui.entered()) save(mod, point);
            if (ui.button("waypoint+no", "Cancel", right - 142, mid - 15, 72, 30, Ui.Style.QUIET)) editing = null;
            return;
        }
        if (point == deleting) {
            c.text("Delete " + point.name + "?", left + 16, mid, 14, Weight.STRONG, Theme.TEXT);
            if (ui.button("waypoint-delete+ok", "Delete", right - 84, mid - 15, 84, 30, Ui.Style.DANGER)) {
                mod.remove(point);
                deleting = null;
            }
            if (ui.button("waypoint-delete+no", "Keep", right - 164, mid - 15, 72, 30, Ui.Style.QUIET)) deleting = null;
            return;
        }
        swatch(ui, mod, point, id, left + 16, mid - SWATCH / 2);
        c.text(point.name, left + 52, mid - 9, 14, Weight.STRONG, point.shown ? Theme.TEXT : Theme.MUTED);
        c.text(point.x + ", " + point.y + ", " + point.z, left + 52, mid + 10, 12, Theme.MUTED);
        if (ui.iconButton(id + "+delete", Icons.TRASH_2, "Delete", right - 32, mid - 16, 32, Theme.MUTED)) {
            deleting = point;
            editing = null;
        }
        if (ui.iconButton(id + "+edit", Icons.PENCIL, "Edit", right - 66, mid - 16, 32, Theme.MUTED)) edit(ui, point);
        if (ui.iconButton(id + "+shown", point.shown ? Icons.EYE : Icons.EYE_OFF, point.shown ? "Hide it" : "Show it", right - 100, mid - 16, 32, Theme.MUTED)) {
            point.shown = !point.shown;
            mod.changed();
        }
    }

    private void swatch(Ui ui, Waypoints mod, Waypoint point, String id, float left, float top) {
        Canvas c = ui.c;
        c.rect(left, top, SWATCH, SWATCH, 6, point.colour);
        c.border(left, top, SWATCH, SWATCH, 6, 1, ui.hit(left, top, SWATCH, SWATCH) ? Theme.TEXT : Theme.HAIRLINE_STRONG);
        if (!ui.clicked(left, top, SWATCH, SWATCH)) return;
        float step = SWATCH + 8;
        ui.openPopup(id + "+colour", left, top, SWATCH, SWATCH, Waypoint.COLOURS.length * step + 16, SWATCH + 24, () -> {
            for (int i = 0; i < Waypoint.COLOURS.length; i++) {
                float at = 12 + i * step;
                int colour = Waypoint.COLOURS[i];
                c.rect(at, 12, SWATCH, SWATCH, 6, colour);
                c.border(at, 12, SWATCH, SWATCH, 6, 1, colour == point.colour || ui.hit(at, 12, SWATCH, SWATCH) ? Theme.TEXT : Theme.HAIRLINE_STRONG);
                if (!ui.clicked(at, 12, SWATCH, SWATCH)) continue;
                point.colour = colour;
                mod.changed();
                ui.closePopup();
            }
        });
    }

    private void edit(Ui ui, Waypoint point) {
        editing = point;
        deleting = null;
        name = point.name;
        x = Integer.toString(point.x);
        y = Integer.toString(point.y);
        z = Integer.toString(point.z);
        ui.focusAll("waypoint-name");
    }

    /** A number that isn't one leaves what was there. */
    private void save(Waypoints mod, Waypoint point) {
        Waypoint typed = new Waypoint(name.isBlank() ? point.name : name.strip(), whole(x, point.x), whole(y, point.y), whole(z, point.z), point.colour);
        point.name = typed.name;
        point.x = typed.x;
        point.y = typed.y;
        point.z = typed.z;
        mod.changed();
        editing = null;
    }

    private static int whole(String text, int otherwise) {
        double number = Numbers.in(text);
        return Double.isNaN(number) ? otherwise : (int) Math.floor(number);
    }
}
