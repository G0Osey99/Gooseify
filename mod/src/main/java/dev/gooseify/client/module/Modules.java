package dev.gooseify.client.module;

import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.hypixel.HypixelMods;
import dev.gooseify.client.module.hud.HudMods;
import dev.gooseify.client.module.pvp.PvpMods;
import dev.gooseify.client.replay.Replays;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Every module, and the calls that reach them. The modules themselves are constants in HudMods, PvpMods and so on. */
public final class Modules {
    private static final List<Module> ALL = new ArrayList<>();
    private static final List<HudModule> HUDS = new ArrayList<>();

    public static final General GENERAL = new General();

    static {
        HudMods.register();
        PvpMods.register();
        HypixelMods.register();
        Replays.register();
    }

    private Modules() {
    }

    public static <M extends Module> M add(M module) {
        for (Module other : ALL) if (other.id.equals(module.id)) throw new IllegalStateException("Two modules called " + module.id);
        ALL.add(module);
        if (module instanceof HudModule hud) HUDS.add(hud);
        return module;
    }

    /** Everything the player can switch on, in the menu's order. */
    public static List<Module> all() {
        return Collections.unmodifiableList(ALL);
    }

    public static List<HudModule> huds() {
        return HUDS;
    }

    public static Module byId(String id) {
        for (Module module : ALL) if (module.id.equals(id)) return module;
        return null;
    }

    // --- Events ---

    public static void tick() {
        if (Minecraft.getInstance().world == null || Minecraft.getInstance().player == null) return;
        for (Module module : ALL) if (module.active()) module.tick();
    }

    public static void frame(float tickDelta) {
        for (Module module : ALL) if (module.active()) module.frame(tickDelta);
    }

    public static void keyPressed(int code) {
        for (Module module : ALL) if (module.active()) module.keyPressed(code);
    }

    /** True if a module wants the line hidden. */
    public static boolean chat(String formatted, String plain) {
        boolean hide = false;
        for (Module module : ALL) if (module.active()) hide |= module.chat(formatted, plain);
        return hide;
    }

    public static void worldChanged() {
        for (Module module : ALL) if (module.active()) module.worldChanged();
    }
}
