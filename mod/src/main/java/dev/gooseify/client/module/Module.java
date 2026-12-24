package dev.gooseify.client.module;

import dev.gooseify.client.config.Config;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Colour;
import dev.gooseify.client.setting.Key;
import dev.gooseify.client.setting.Setting;
import dev.gooseify.client.setting.Slider;
import dev.gooseify.client.setting.Text;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.Server;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * One feature the player can switch on. Subclasses declare settings as fields and override the hooks they need;
 * mixins ask {@link #active()} before changing anything.
 */
public abstract class Module {
    protected static final Minecraft mc = Minecraft.getInstance();

    public final String id;
    public final String name;
    /** One plain sentence for the tile and the settings page. */
    public final String about;
    public final char icon;
    public final Category category;
    private final List<Setting<?>> settings = new ArrayList<>();
    private final boolean initiallyOn;
    private String keywords = "";
    private String blockedReason;
    private boolean on;

    protected Module(String id, String name, String about, char icon, Category category, boolean initiallyOn) {
        this.id = id;
        this.name = name;
        this.about = about;
        this.icon = icon;
        this.category = category;
        this.initiallyOn = initiallyOn;
        this.on = initiallyOn;
    }

    // --- Declaring ---

    protected final <S extends Setting<?>> S add(S setting) {
        for (Setting<?> other : settings) {
            if (other.id.equals(setting.id)) throw new IllegalStateException(id + " has two settings called " + setting.id);
        }
        settings.add(setting);
        setting.onChange(Config::changed);
        return setting;
    }

    protected final Toggle toggle(String id, String name, boolean initial) {
        return add(new Toggle(id, name, initial));
    }

    protected final Slider slider(String id, String name, double initial, double min, double max, double step) {
        return add(new Slider(id, name, initial, min, max, step));
    }

    protected final <E extends Enum<E>> Choice<E> choice(String id, String name, E initial) {
        return add(new Choice<>(id, name, initial));
    }

    protected final Colour colour(String id, String name, int argb) {
        return add(new Colour(id, name, argb));
    }

    protected final Key key(String id, String name, int code) {
        return add(new Key(id, name, code));
    }

    protected final Text text(String id, String name, String initial, int maxLength) {
        return add(new Text(id, name, initial, maxLength));
    }

    /** Other words players search for this by. */
    protected final void keywords(String words) {
        keywords = words.toLowerCase(Locale.ROOT);
    }

    /** Hypixel doesn't allow this, so it does nothing there. The reason is shown on its page. */
    protected final void blockedOnHypixel(String reason) {
        blockedReason = reason;
    }

    // --- State ---

    /** What the player chose. */
    public final boolean isOn() {
        return on;
    }

    /** Whether a new install has it switched like this. */
    public final boolean isInitiallyOn() {
        return initiallyOn;
    }

    /** On, and allowed on this server. */
    public final boolean active() {
        return on && !blockedHere();
    }

    public final boolean blockedHere() {
        return blockedReason != null && Server.onHypixel();
    }

    /** Null unless Hypixel's rules forbid this. */
    public final String blockedReason() {
        return blockedReason;
    }

    public final void setOn(boolean next) {
        if (on == next) return;
        on = next;
        if (on) onEnable();
        else onDisable();
        Config.changed();
    }

    public final List<Setting<?>> settings() {
        return Collections.unmodifiableList(settings);
    }

    public void reset() {
        reset(settings);
    }

    public final void reset(List<Setting<?>> some) {
        some.forEach(Setting::reset);
        for (Setting<?> setting : some) if (setting instanceof Colour colour) colour.setChroma(false);
        Config.changed();
    }

    /** Back to how a new install has it, for loading a profile. */
    public void resetAll() {
        reset();
        setOn(initiallyOn);
    }

    public final boolean matches(String search) {
        String haystack = (name + " " + about + " " + keywords).toLowerCase(Locale.ROOT);
        for (String word : search.toLowerCase(Locale.ROOT).split("\\s+")) if (!haystack.contains(word)) return false;
        return true;
    }

    // --- Hooks, called only while active ---

    protected void onEnable() {
    }

    protected void onDisable() {
    }

    /** Twenty times a second, in a world. */
    public void tick() {
    }

    /** Every frame, before the world is drawn. */
    public void frame(float tickDelta) {
    }

    /** A key or mouse button went down with no screen open. */
    public void keyPressed(int code) {
    }

    /** A chat line arrived, with and without colour codes. Return true to hide it. */
    public boolean chat(String formatted, String plain) {
        return false;
    }

    /** Joined a server, or moved between Hypixel's servers. */
    public void worldChanged() {
    }
}
