package dev.gooseify.client.hud;

import com.google.gson.JsonObject;
import dev.gooseify.client.config.Config;
import dev.gooseify.client.gfx.Canvas;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.setting.Setting;
import dev.gooseify.client.setting.Toggle;

/**
 * A module that draws a box on the screen the player can move and resize. Each frame {@link #layout} says how big it
 * is (in units), then {@link #draw} draws it from 0, 0.
 */
public abstract class HudModule extends Module {
    public final Place place;
    private final Place initialPlace;
    private Toggle ownStyle, box;
    private HudStyle style;
    protected float width, height;

    protected HudModule(String id, String name, String about, char icon, Category category, boolean initiallyOn, Place place) {
        super(id, name, about, icon, category, initiallyOn);
        this.place = place;
        this.initialPlace = place.copy();
    }

    /**
     * Sets width and height. False when there's nothing to show. With sample set, there must be: the HUD editor and
     * the settings preview show it with made-up content.
     */
    public abstract boolean layout(Canvas c, boolean sample);

    /** Draws what the last layout measured. */
    public abstract void draw(Canvas c, boolean sample);

    /** Adds the usual style settings. Call it last in the constructor. */
    protected final void styled() {
        styled(true);
    }

    /** ourFont: false when the text is in the game's font, which has no weight or label colour to choose. */
    protected final void styled(boolean ourFont) {
        ownStyle = toggle("own-style", "Its own style", false).group("Style").about("Otherwise it follows HUD style in Settings");
        style = new HudStyle("style-", "Style", ownStyle::on);
        for (Setting<?> setting : ourFont ? style.settings() : style.boxSettings()) add(setting);
    }

    public final HudStyle style() {
        return ownStyle != null && ownStyle.on() ? style : Modules.GENERAL.hudStyle;
    }

    /** For a mod that does more than draw its box: the setting that hides only the box. */
    protected final void boxShownBy(Toggle toggle) {
        box = toggle;
    }

    /** Whether removing it from the screen leaves the mod on. */
    public final boolean hasOwnSwitch() {
        return box != null;
    }

    /** Whether the player wants it on the screen. */
    public final boolean onScreen() {
        return isOn() && (box == null || box.on());
    }

    public final void setOnScreen(boolean shown) {
        if (box == null) setOn(shown);
        else box.set(shown);
    }

    /** False for HUDs that draw at their own fixed place, such as the crosshair. */
    public boolean movable() {
        return true;
    }

    public final float width() {
        return width;
    }

    public final float height() {
        return height;
    }

    public final boolean isMoved() {
        return !place.same(initialPlace);
    }

    public final void resetPlace() {
        place.set(initialPlace);
        Config.changed();
    }

    @Override
    public void resetAll() {
        super.resetAll();
        place.set(initialPlace);
    }

    public final JsonObject savePlace() {
        return place.save();
    }
}
