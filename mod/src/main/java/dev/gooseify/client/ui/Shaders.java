package dev.gooseify.client.ui;

import com.ventooth.swansong.resources.ShaderPackManager;
import com.ventooth.swansong.shader.config.ConfigEntry;
import com.ventooth.swansong.shader.loader.config.ConfigChoice;
import com.ventooth.swansong.shader.loader.config.ConfigProfile;
import com.ventooth.swansong.shader.preprocessor.Option;
import dev.gooseify.client.Gooseify;
import dev.rdh.cera.Cera;
import dev.rdh.cera.CeraConfig;
import dev.rdh.cera.CeraConfig.OldLighting;
import dev.rdh.cera.ext.CeraMinecraftExtension;
import dev.rdh.cera.modules.shaders.CeraShaderEngine;
import dev.rdh.cera.modules.shaders.ShaderPacksScreen;
import it.unimi.dsi.fastutil.objects.ObjectList;
import net.minecraft.client.Minecraft;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.ToDoubleFunction;
import java.util.function.ToIntFunction;

/**
 * Cera's shader packs: which there are, which one is on, and what can be changed about them. Only for when Cera is
 * there, and nothing here draws. docs/MOD.md says what to check when it updates.
 */
final class Shaders {
    static final String OFF = ShaderPackManager.DISABLED_SHADER_PACK_NAME;
    /** A choice between more than this many is a slider: the list wouldn't fit. */
    private static final int MANY = 12, FEW = 5;

    enum Kind { TOGGLE, CHOICE, SLIDER, PAGE, FIXED }

    /** Something to change, or a page with more of them. */
    static final class Entry {
        final String id, name, about, tip;
        final Kind kind;
        final int count;
        /** Whether the shaders load again as soon as it's changed. */
        final boolean reloads;
        final PackPage opens;
        /** Which value it has before anyone changes it. Below 0 if there's no such value. */
        final int start;
        private final String[] labels;
        private final IntSupplier at;
        private final IntConsumer set;

        private Entry(String id, String name, String about, String tip, Kind kind, boolean reloads, PackPage opens, String[] labels, int start, IntSupplier at, IntConsumer set) {
            this.id = id;
            this.name = name;
            this.about = about;
            this.tip = tip;
            this.kind = kind;
            this.reloads = reloads;
            this.opens = opens;
            this.labels = labels;
            this.start = start;
            this.at = at;
            this.set = set;
            count = labels.length;
        }

        /** Which of its values it has, from 0. */
        int at() {
            int now = at.getAsInt();
            return now < 0 ? count : now;
        }

        /** What it can be. A profile is none of those once something it sets was changed by hand. */
        String[] labels() {
            if (at() < count) return labels;
            String[] all = Arrays.copyOf(labels, count + 1);
            all[count] = Words.of("gui.swansong.shaders.profile.custom");
            return all;
        }

        String text() {
            return labels()[at()];
        }

        /** The number it has at one of its values. Not a number if it only says a word there. */
        double number(int at) {
            return Numbers.in(labels[at]);
        }

        void set(int to) {
            if (to < count && to != at()) set.accept(to);
        }

        boolean matches(String search) {
            return Arrays.stream(search.toLowerCase().split("\\s+")).allMatch(word -> name.toLowerCase().contains(word) || tip.toLowerCase().contains(word));
        }
    }

    /** A page of a pack's own settings. {@code id} is the way to it, and the same after the pack was loaded again. */
    record PackPage(String id, String title, List<List<Entry>> groups, Runnable reset) {
    }

    /** Everything a pack lets you change. The first page is the one it starts with. */
    private record Pack(ConfigEntry.RootScreen root, Map<String, PackPage> pages) {
    }

    private final CeraShaderEngine engine = ((CeraMinecraftExtension) Minecraft.getInstance()).cera$getShaderEngine();
    private final ShaderPackManager packs = engine.shaderPacks();
    /** For every pack. */
    final List<Entry> quality;
    private Pack pack;

    /** Throws if an update of Cera changed so much that this can't show it. */
    Shaders() throws ReflectiveOperationException {
        float[] qualities = (float[]) read(ShaderPacksScreen.class, null, "QUALITIES"), depths = (float[]) read(ShaderPacksScreen.class, null, "HAND_DEPTHS");
        OldLighting[] lightings = OldLighting.values();
        quality = List.of(
                times("render_quality", "Less than 1x is faster, more is sharper", qualities, false, from -> from.renderQuality, to -> Cera.CONFIG.renderQuality = (float) to),
                times("shadow_quality", "How sharp the shadows are", qualities, true, from -> from.shadowQuality, to -> Cera.CONFIG.shadowQuality = (float) to),
                times("hand_depth", "For packs that blur what's close to you", depths, false, from -> from.handDepth, to -> Cera.CONFIG.handDepth = (float) to),
                ofCera("old_lighting", "Darker sides on blocks, as without shaders. Default leaves it to the pack", true,
                        Arrays.stream(lightings).map(each -> Words.of(each.key())).toArray(String[]::new), from -> from.oldLighting.ordinal(), to -> Cera.CONFIG.oldLighting = lightings[to]));
        refresh();
    }

    private Entry times(String id, String about, float[] values, boolean reloads, ToDoubleFunction<CeraConfig> get, DoubleConsumer set) {
        String[] labels = new String[values.length];
        for (int i = 0; i < labels.length; i++) labels[i] = (values[i] == (int) values[i] ? String.valueOf((int) values[i]) : String.valueOf(values[i])) + "x";
        return ofCera(id, about, reloads, labels, from -> nearest(values, get.applyAsDouble(from)), to -> set.accept(values[to]));
    }

    /** Its file can say anything. */
    static int nearest(float[] values, double to) {
        int best = 0;
        for (int i = 1; i < values.length; i++) if (Math.abs(values[i] - to) < Math.abs(values[best] - to)) best = i;
        return best;
    }

    private Entry ofCera(String id, String about, boolean reloads, String[] labels, ToIntFunction<CeraConfig> at, IntConsumer set) {
        String shown = Words.english() ? about : "";
        return new Entry("cera." + id, Words.of("cera.options." + id + ".name"), shown, shown, Kind.CHOICE, reloads, null, labels, at.applyAsInt(new CeraConfig()), () -> at.applyAsInt(Cera.CONFIG), to -> {
            set.accept(to);
            Cera.CONFIG_STORAGE.save();
            // With no pack on, that would only load the world's blocks again.
            if (reloads && on()) engine.scheduleShaderPackReload();
        });
    }

    // --- Packs ---

    /** Looks for packs put into the folder. */
    void look() {
        packs.refreshShaderPackNames();
        // Its switch only takes the built-in one out of the list.
        if (packs.isReferencePack(current()) && !names().contains(current())) use(OFF);
    }

    /** {@link #OFF} and what's in the folder, by file name. */
    List<String> names() {
        return packs.getShaderPackNames();
    }

    String current() {
        return packs.getCurrentShaderPackName();
    }

    /** Whether a pack is loaded. */
    boolean on() {
        return engine.isInitializedImpl();
    }

    String title(String name) {
        if (name.equals(OFF)) return Words.of("options.off");
        if (packs.isReferencePack(name)) return Words.of("cera.shaders.default");
        return Ui.unformatted(name).replaceFirst("(?i)\\.zip$", "").strip();
    }

    /** Cera loads it before it draws the next frame. If it can't, it's off again after that. */
    void use(String name) {
        finish();
        packs.setShaderPackByName(name);
    }

    Path folder() {
        return packs.getShaderPacksDir().toAbsolutePath();
    }

    // --- A pack's own settings ---

    /** Its first page. Null if there's no pack on, or if it has nothing to change. */
    PackPage first() {
        return pack == null ? null : pack.pages.get("");
    }

    /** Null if there's no such page in this pack. */
    PackPage page(String id) {
        return pack == null ? null : pack.pages.get(id);
    }

    /** By page, each only where it comes first: packs put some on two pages. */
    Map<PackPage, List<Entry>> find(String search) {
        Map<PackPage, List<Entry>> found = new LinkedHashMap<>();
        List<String> seen = new ArrayList<>();
        for (PackPage page : pack.pages.values()) {
            for (List<Entry> group : page.groups) {
                for (Entry entry : group) {
                    if (entry.kind == Kind.PAGE || !entry.matches(search) || seen.contains(entry.id)) continue;
                    seen.add(entry.id);
                    found.computeIfAbsent(page, p -> new ArrayList<>()).add(entry);
                }
            }
        }
        return found;
    }

    /** Whether something was changed that shows only once the shaders load again. */
    boolean changed() {
        return pack != null && pack.root.isModified();
    }

    /** Saves that, and has Cera load the shaders again before the next frame. */
    void finish() {
        if (!changed()) return;
        pack.root.save();
        packs.saveShaderSettings();
    }

    void undo() {
        pack.root.cancel();
    }

    /** Reads the settings again if another pack was loaded, or the same one again. */
    void refresh() throws ReflectiveOperationException {
        ConfigEntry.RootScreen root = engine.configScreen();
        if (root == (pack == null ? null : pack.root)) return;
        pack = null;
        if (root == null) return;
        Map<String, PackPage> pages = new LinkedHashMap<>();
        PackPage first = read(root, "", root::fullReset, new IdentityHashMap<>(), pages);
        if (!first.groups.isEmpty()) pack = new Pack(root, pages);
    }

    private static PackPage read(ConfigEntry.Screen screen, String id, Runnable reset, Map<ConfigEntry.Screen, PackPage> done, Map<String, PackPage> pages) throws ReflectiveOperationException {
        PackPage page = new PackPage(id, Words.plain(screen.screenTitle()).strip(), new ArrayList<>(), reset);
        // Before what's in it, which can lead back here.
        done.put(screen, page);
        pages.put(id, page);
        List<ConfigEntry> entries = screen.entries();
        int columns = Math.max(1, screen.columnsHint());
        List<Entry> group = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            // Packs lay their settings out in columns, and part them with a line that's empty in all of them.
            if (i % columns == 0 && !group.isEmpty() && entries.subList(i, Math.min(i + columns, entries.size())).stream().allMatch(each -> each == null)) {
                page.groups.add(group);
                group = new ArrayList<>();
            }
            if (entries.get(i) == null) continue;
            Entry entry = read(entries.get(i), id + "/" + i, done, pages);
            if (entry != null) group.add(entry);
        }
        if (!group.isEmpty()) page.groups.add(group);
        return page;
    }

    @SuppressWarnings("unchecked")
    private static Entry read(ConfigEntry entry, String way, Map<ConfigEntry.Screen, PackPage> done, Map<String, PackPage> pages) throws ReflectiveOperationException {
        String name = Words.plain(entry.optionName()).strip(), tip = sentences(entry.description()), about = Words.firstSentence(tip);
        // Without the full stop, like our own, if there's nothing else to say.
        if (about.length() + 1 >= tip.length()) tip = about;
        switch (entry) {
            case ConfigEntry.Screen screen -> {
                PackPage page = done.containsKey(screen) ? done.get(screen) : read(screen, way, screen::reset, done, pages);
                return new Entry(way, name, about, tip, Kind.PAGE, false, page, new String[0], -1, () -> 0, to -> {
                });
            }
            case ConfigChoice choice -> {
                Option option = (Option) read(ConfigChoice.class, choice, "option");
                String id = "pack." + option.name;
                // They only say what they are now, so they're each of their values for a moment.
                int now = option.getValueIndex();
                if (choice instanceof ConfigEntry.Toggleable toggle) {
                    option.setToDefault();
                    int start = toggle.getValue() ? 1 : 0;
                    option.setValueIndex(now);
                    return new Entry(id, name, about, tip, Kind.TOGGLE, false, null, new String[2], start, () -> toggle.getValue() ? 1 : 0, to -> toggle.setValue(to == 1));
                }
                String[] labels = new String[option.getValueCount()];
                for (int i = 0; i < labels.length; i++) {
                    option.setValueIndex(i);
                    labels[i] = Words.plain(choice.valueName()).strip();
                }
                option.setToDefault();
                int start = option.getValueIndex();
                option.setValueIndex(now);
                boolean slides = labels.length > (choice instanceof ConfigEntry.Draggable ? FEW : MANY);
                return new Entry(id, name, about, tip, slides ? Kind.SLIDER : Kind.CHOICE, false, null, labels, start, option::getValueIndex, option::setValueIndex);
            }
            case ConfigProfile profile -> {
                List<ConfigProfile.Profile> all = (List<ConfigProfile.Profile>) read(ConfigProfile.class, profile, "profiles");
                ObjectList<Option> options = (ObjectList<Option>) read(ConfigProfile.class, profile, "allOptions");
                String[] labels = all.stream().map(each -> Words.plain(each.localizedName()).strip()).toArray(String[]::new);
                return new Entry("pack+profile", name, about, tip, labels.length > MANY ? Kind.SLIDER : Kind.CHOICE, false, null, labels, -1, () -> {
                    // The last that fits, as Cera has it: the later ones usually say more.
                    for (int i = all.size() - 1; i >= 0; i--) if (all.get(i).matches(options, false)) return i;
                    return -1;
                }, to -> all.get(to).apply(options));
            }
            case ConfigEntry.Fixed fixed -> {
                return new Entry(way, name, about, tip, Kind.FIXED, false, null, new String[]{Words.plain(fixed.valueName()).strip()}, -1, () -> 0, to -> {
                });
            }
            default -> {
                Gooseify.LOG.warn("The shader pack has a setting we can't show: {} is a {}", name, entry.getClass().getName());
                return null;
            }
        }
    }

    /** Cera has cut the text into lines for its tips, with a dash before each sentence. */
    static String sentences(List<String> lines) {
        StringBuilder text = new StringBuilder();
        for (String line : lines) {
            String plain = Ui.unformatted(line);
            boolean starts = plain.startsWith("- ");
            plain = (starts ? plain.substring(2) : plain).strip();
            if (plain.isEmpty()) continue;
            if (!text.isEmpty()) text.append(starts && ".!?".indexOf(text.charAt(text.length() - 1)) < 0 ? ". " : " ");
            text.append(plain);
        }
        return text.toString();
    }

    /** Cera shares everything but these. */
    private static Object read(Class<?> type, Object from, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(from);
    }
}
