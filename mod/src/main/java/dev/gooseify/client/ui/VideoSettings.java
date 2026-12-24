package dev.gooseify.client.ui;

import dev.rdh.argentum.impl.gui.ArgentumOptionPages;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resource.language.I18n;
import org.embeddedt.embeddium.impl.gui.CeleritasVideoOptionsController;
import org.embeddedt.embeddium.impl.gui.frame.tab.Tab;
import org.embeddedt.embeddium.impl.gui.framework.TextComponent;
import org.taumc.celeritas.api.OptionGUIConstructionEvent;
import org.taumc.celeritas.api.options.OptionIdentifier;
import org.taumc.celeritas.api.options.control.Control;
import org.taumc.celeritas.api.options.control.ControlValueFormatter;
import org.taumc.celeritas.api.options.control.CyclingControl;
import org.taumc.celeritas.api.options.control.SliderControl;
import org.taumc.celeritas.api.options.control.TickBoxControl;
import org.taumc.celeritas.api.options.structure.Option;
import org.taumc.celeritas.api.options.structure.OptionFlag;
import org.taumc.celeritas.api.options.structure.OptionGroup;
import org.taumc.celeritas.api.options.structure.OptionPage;
import org.taumc.celeritas.api.options.structure.OptionStorage;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * The video settings of Argentum and the mods that add to it, read from their own lists. They know what a setting
 * is called, what it allows and where it's saved, so a mod's new setting shows up by itself. Only for when Argentum
 * is there, and nothing here draws. docs/MOD.md says what to check when one of those mods updates.
 */
public final class VideoSettings {
    /** What a page holds, or what it opens instead. Its id is the last part of the mods' own, like "entities". */
    public record Page(String id, String title, List<List<Row>> groups, Runnable opens) {
    }

    /** Pages too small to have one to themselves, and where they go. */
    private static final Map<String, String> INTO = Map.of("argentum.advanced", "performance", "sarcio.options", "misc", "cera.shader_options", "shader_packs");
    /** The order in the sidebar. A page that isn't here comes last. */
    private static final List<String> ORDER = List.of("general", "quality", "performance", "world", "environment", "entities", "particles",
            "colors", "camera_effects", "interfaces", "debug_hud", "misc", "shader_packs");
    /** A slider with no more values than this is a choice between them. */
    private static final int FEW = 5;

    public enum Kind { TOGGLE, CHOICE, SLIDER }

    /** One setting. */
    public static final class Row {
        public final String id, name, about, tip;
        public final Kind kind;
        /** What a choice can be. */
        public final String[] labels;
        private final Object[] values;
        private final int min, step, count;
        private final ControlValueFormatter format;
        private final Option<Object> option;

        @SuppressWarnings("unchecked")
        private Row(Option<?> option) throws ReflectiveOperationException {
            this.option = (Option<Object>) option;
            name = Words.plain(text(option.getName()));
            id = option.getId() == null ? name : option.getId().getModId() + "." + option.getId().getPath();
            String all = option.getTooltip() == null ? "" : text(option.getTooltip()).strip();
            about = Words.firstSentence(all);
            Control<?> control = option.getControl();
            switch (control) {
                case TickBoxControl ignored -> {
                    kind = Kind.TOGGLE;
                    values = new Object[]{false, true};
                    count = 2;
                    labels = null;
                    min = step = 0;
                    format = null;
                }
                case CyclingControl<?> cycling -> {
                    kind = Kind.CHOICE;
                    values = (Object[]) read(CyclingControl.class, cycling, "allowedValues");
                    labels = Arrays.stream(cycling.getNames()).map(each -> Words.plain(text(each))).toArray(String[]::new);
                    count = values.length;
                    min = step = 0;
                    format = null;
                }
                case SliderControl slider -> {
                    min = (int) read(SliderControl.class, slider, "min");
                    step = (int) read(SliderControl.class, slider, "interval");
                    count = ((int) read(SliderControl.class, slider, "max") - min) / step + 1;
                    format = (ControlValueFormatter) read(SliderControl.class, slider, "mode");
                    kind = count > FEW ? Kind.SLIDER : Kind.CHOICE;
                    values = null;
                    labels = kind == Kind.SLIDER ? null : IntStream.range(0, count).mapToObj(i -> words(min + i * step)).toArray(String[]::new);
                }
                default -> throw new IllegalStateException("No control of ours for " + control.getClass() + " of " + id);
            }
            String more = kind != Kind.SLIDER ? "" : "\nThe left and right arrow keys move it one step.";
            if (option.getImpact() != null) more += "\nEffect on performance: " + text(option.getImpact().getLocalizedName()).toLowerCase();
            // Without the full stop, like our own, if there's nothing else to say.
            tip = more.isEmpty() && about.length() + 1 >= all.length() ? about : (all + more).strip();
            // Whatever wouldn't work while drawing shows up here, where there is still the other screen to open.
            option.isAvailable();
            option.hasChanged();
            at();
            if (kind == Kind.SLIDER) valueText();
        }

        public boolean available() {
            return option.isAvailable();
        }

        /** How many values there are. */
        public int count() {
            return count;
        }

        /** Which of them it has now, from 0. A switch has off and on. */
        public int at() {
            Object value = option.getValue();
            int at = values == null ? Math.round(((Integer) value - min) / (float) step) : Arrays.asList(values).indexOf(value);
            return Math.clamp(at, 0, count - 1);
        }

        /** What a slider says next to it. */
        public String valueText() {
            return words((Integer) option.getValue());
        }

        private String words(int value) {
            return Words.plain(text(format.format(value)));
        }

        public boolean matches(String search) {
            return Arrays.stream(search.toLowerCase().split("\\s+")).allMatch(word -> name.toLowerCase().contains(word) || tip.toLowerCase().contains(word));
        }

        /** Whether changing it loads every texture again, which stops the game for a moment. */
        public boolean reloads() {
            return option.getFlags().contains(OptionFlag.REQUIRES_ASSET_RELOAD);
        }

    }

    public final List<Page> pages;
    private final List<Row> rows = new ArrayList<>();
    private final Set<OptionStorage<?>> unsaved = new HashSet<>();
    private final EnumSet<OptionFlag> flags = EnumSet.noneOf(OptionFlag.class);
    private boolean touched;
    /** Until the game starts again. */
    private static boolean restart;

    /** Throws if one of the mods has changed so much that this can't show it. */
    public VideoSettings() throws ReflectiveOperationException {
        // As Argentum's own screen does it: its pages first, then every other mod adds to them.
        List<OptionPage> found = new ArrayList<>(ArgentumOptionPages.create());
        OptionGUIConstructionEvent.BUS.post(new OptionGUIConstructionEvent(found));
        // Several mods have a page for the same thing, and those are one page here.
        Map<String, Page> pages = new LinkedHashMap<>();
        Set<String> guests = new HashSet<>();
        for (OptionPage page : found) {
            List<List<Row>> groups = new ArrayList<>();
            for (OptionGroup group : page.getGroups()) {
                List<Row> mine = new ArrayList<>();
                for (Option<?> option : group.getOptions()) mine.add(new Row(option));
                if (!mine.isEmpty()) groups.add(mine);
                rows.addAll(mine);
            }
            add(pages, guests, page.getId(), page.getName(), groups, null);
        }
        for (List<Tab<?>> tabs : new Extra(found).tabs().values()) {
            for (Tab<?> tab : tabs) add(pages, guests, tab.id(), tab.title(), List.of(), () -> tab.onSelectFunction().get());
        }
        this.pages = pages.values().stream().sorted(Comparator.comparingInt(page -> ORDER.contains(page.id()) ? ORDER.indexOf(page.id()) : ORDER.size())).toList();
    }

    private static void add(Map<String, Page> pages, Set<String> guests, OptionIdentifier<Void> id, TextComponent name, List<List<Row>> groups, Runnable opens) {
        String into = INTO.get(id.getModId() + "." + id.getPath()), key = into == null ? id.getPath() : into, title = Words.plain(text(name));
        Page there = pages.get(key);
        if (there == null) {
            pages.put(key, new Page(key, title, groups, opens));
            if (into != null) guests.add(key);
            return;
        }
        // A page that only had a guest so far gets its own name and settings on top.
        boolean owner = into == null && guests.remove(key);
        List<List<Row>> all = new ArrayList<>(owner ? groups : there.groups());
        all.addAll(owner ? there.groups() : groups);
        pages.put(key, new Page(key, owner ? title : there.title(), all, there.opens() == null ? opens : there.opens()));
    }

    /** Asks for the pages that open a screen of their own, like Cera's shader packs. */
    private static final class Extra extends CeleritasVideoOptionsController {
        Extra(List<OptionPage> pages) {
            super(() -> {
            }, pages, null);
        }

        Map<String, List<Tab<?>>> tabs() {
            Map<String, List<Tab<?>>> tabs = new LinkedHashMap<>();
            createExtraTabs(tabs);
            return tabs;
        }
    }

    // --- Changing ---

    /** Gives a setting one of its values, counted from 0. */
    public void set(Row row, int at) {
        if (at == row.at()) return;
        row.option.setValue(row.values == null ? (Object) (row.min + at * row.step) : row.values[at]);
        touched = true;
        // Nothing has to be built again for it, so it shows while the slider still moves.
        if (row.option.getFlags().isEmpty()) apply(row);
    }

    private void apply(Row row) {
        flags.addAll(row.option.getFlags());
        row.option.applyChanges();
        unsaved.add(row.option.getStorage());
    }

    /** Applies and saves what was changed. Not while drawing: it can resize the window or load the world's blocks again. */
    void settle() {
        settle(false);
    }

    /** The same, with the ones that load every texture again. */
    public void finish() {
        settle(true);
    }

    private void settle(boolean reload) {
        if (!touched && !reload) return;
        touched = false;
        for (Row row : rows) if (row.option.hasChanged() && (reload || !row.reloads())) apply(row);
        if (unsaved.isEmpty()) return;
        Set<OptionFlag> done = EnumSet.copyOf(flags);
        for (OptionStorage<?> storage : unsaved) storage.save(done);
        unsaved.clear();
        flags.clear();
        Minecraft minecraft = Minecraft.getInstance();
        for (OptionFlag flag : done) {
            switch (flag) {
                case REQUIRES_RENDERER_RELOAD -> minecraft.worldRenderer.reload();
                case REQUIRES_RENDERER_UPDATE -> minecraft.worldRenderer.onViewChanged();
                case REQUIRES_ASSET_RELOAD -> minecraft.reloadResources();
                case REQUIRES_GAME_RESTART -> restart = true;
                case REQUIRES_SHADER_PIPELINE_RELOAD -> {
                    // Argentum does nothing for it either: Cera notices by itself.
                }
            }
        }
    }

    /** Whether some changes wait for {@link #finish}. */
    public boolean waiting() {
        return rows.stream().anyMatch(row -> row.reloads() && row.option.hasChanged());
    }

    /** Whether something changed that only a new start of the game brings. */
    public boolean needsRestart() {
        return restart;
    }

    // --- Words ---

    private static String text(TextComponent text) {
        return switch (text) {
            case TextComponent.Literal literal -> literal.text();
            case TextComponent.Translatable words -> {
                String key = words.keys().getFirst(), translated = I18n.translate(key, words.args().stream().map(arg -> arg instanceof TextComponent t ? text(t) : arg).toArray());
                yield translated.equals(key) ? Words.fromKey(key) : translated;
            }
            case TextComponent.Styled styled -> text(styled.inner());
            default -> throw new IllegalStateException("No words for " + text.getClass());
        };
    }

    /** Argentum shares everything but what its sliders and choices allow. */
    private static Object read(Class<?> type, Object control, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(control);
    }
}
