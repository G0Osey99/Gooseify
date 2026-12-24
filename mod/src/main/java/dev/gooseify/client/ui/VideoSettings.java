package dev.gooseify.client.ui;

import dev.gooseify.client.Gooseify;
import dev.rdh.argentum.impl.gui.ArgentumOptionPages;
import net.minecraft.client.Minecraft;
import net.minecraft.client.options.GameOptions;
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
import org.taumc.celeritas.api.options.binding.OptionBinding;
import org.taumc.celeritas.api.options.control.TickBoxControl;
import org.taumc.celeritas.api.options.structure.Option;
import org.taumc.celeritas.api.options.structure.OptionFlag;
import org.taumc.celeritas.api.options.structure.OptionGroup;
import org.taumc.celeritas.api.options.structure.OptionImpl;
import org.taumc.celeritas.api.options.structure.OptionPage;
import org.taumc.celeritas.api.options.structure.OptionStorage;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * The video settings of Argentum and the mods that add to it, read from their own lists. They know what a setting
 * allows and where it's saved, and {@link VideoLayout} where we have it and what we call it. A mod's new setting shows up
 * by itself. Only for when Argentum is there, and nothing here draws. docs/MOD.md says what to check when one of those
 * mods updates.
 */
public final class VideoSettings {
    /** What a page holds, and a screen it can open. Its id is the last part of the mods' own, like "entities". */
    public record Page(String id, String title, String note, List<Group> groups, Runnable opens) {
    }

    /** {@code pairs} are plain switches, two beside each other. */
    public record Group(String title, boolean pairs, List<Row> rows) {
    }

    /** A slider with no more values than this is a choice between them. */
    private static final int FEW = 5;

    /** Sliders that go in big steps, but whose mod takes everything between them too: 144 frames for a screen of 144 Hz. */
    private static final Set<String> EXACT = Set.of("minecraft.max_frame_rate");

    private static final int LAST = Integer.MAX_VALUE;
    /**
     * Which value Minecraft's own have in a new install, and the others that the launcher sets there (SEEDS in
     * tools/channel.mjs). What the rest have is asked of their mods.
     */
    static final Map<String, Integer> STARTS = Map.ofEntries(
            Map.entry("minecraft.render_distance", 10), Map.entry("minecraft.brightness", 0), Map.entry("minecraft.gui_scale", 0),
            Map.entry("minecraft.max_frame_rate", LAST), Map.entry("minecraft.vsync", 0), Map.entry("minecraft.fullscreen", 0),
            Map.entry("minecraft.graphics_mode", 1), Map.entry("minecraft.smooth_lighting", 2), Map.entry("minecraft.alternate_blocks", 1),
            Map.entry("minecraft.entity_shadows", 1), Map.entry("minecraft.mipmap_levels", 4), Map.entry("minecraft.view_bobbing", 1),
            Map.entry("minecraft.particles", 0), Map.entry("minecraft.clouds", 3), Map.entry("minecraft.anaglyph", 0),
            Map.entry("cera.optifine_cosmetics", 0));
    /** Settings of the mods that nobody has touched, by their class. */
    private static final Map<Class<?>, Object> FRESH = new HashMap<>();

    public enum Kind { TOGGLE, CHOICE, SLIDER }

    /** One setting. */
    public static final class Row {
        public final String id, name, about, tip, words;
        public final Kind kind;
        /** What a choice can be. */
        public final String[] labels;
        private final Object[] values;
        /** How many of its values a slider takes in one step. The ones between can be typed. */
        final int together;
        private final int min, step, count, start;
        private final ControlValueFormatter format;
        private final Option<Object> option;

        @SuppressWarnings("unchecked")
        private Row(Option<?> option, Map<String, VideoLayout.Line> lines) throws ReflectiveOperationException {
            this.option = (Option<Object>) option;
            String theirs = Words.plain(text(option.getName()));
            id = option.getId() == null ? theirs : option.getId().getModId() + "." + option.getId().getPath();
            String all = option.getTooltip() == null ? "" : text(option.getTooltip()).strip(), first = Words.firstSentence(all);
            VideoLayout.Line line = lines.get(id);
            // The mods are only in English, but Minecraft has names for its own in every language.
            boolean ours = line != null && !line.name().isEmpty() && (Words.english() || !id.startsWith("minecraft."));
            name = ours ? line.name() : theirs;
            about = line == null ? first : ours ? line.about() : "";
            // Also what guides and other clients call it.
            words = theirs + (line == null ? "" : " " + line.words());
            Control<?> control = option.getControl();
            switch (control) {
                case TickBoxControl ignored -> {
                    kind = Kind.TOGGLE;
                    values = new Object[]{false, true};
                    count = 2;
                    labels = null;
                    min = step = 0;
                    together = 1;
                    format = null;
                }
                case CyclingControl<?> cycling -> {
                    kind = Kind.CHOICE;
                    values = (Object[]) read(CyclingControl.class, cycling, "allowedValues");
                    labels = Arrays.stream(cycling.getNames()).map(each -> Words.label(text(each), Words.english())).toArray(String[]::new);
                    count = values.length;
                    min = step = 0;
                    together = 1;
                    format = null;
                }
                case SliderControl slider -> {
                    min = (int) read(SliderControl.class, slider, "min");
                    int interval = (int) read(SliderControl.class, slider, "interval");
                    together = EXACT.contains(id) ? interval : 1;
                    step = interval / together;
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
            String text = more.isEmpty() && first.length() + 1 >= all.length() ? first : (all + more).strip();
            tip = name.equalsIgnoreCase(theirs) ? text : (theirs + "\n" + text).strip();
            // Whatever wouldn't work while drawing shows up here, where there is still the other screen to open.
            option.isAvailable();
            option.hasChanged();
            at();
            if (kind == Kind.SLIDER) valueText();
            start = Math.min(STARTS.containsKey(id) ? STARTS.get(id) : at(untouched(this.option)), count - 1);
        }

        /** Its value in a new install. Null if its mod can't say. */
        private static Object untouched(Option<Object> option) {
            Object now = option.getStorage().getData();
            // New ones of Minecraft's would come with every key a second time.
            if (now instanceof GameOptions || !(option instanceof OptionImpl)) return null;
            try {
                if (!FRESH.containsKey(now.getClass())) FRESH.put(now.getClass(), now.getClass().getConstructor().newInstance());
                @SuppressWarnings("unchecked")
                OptionBinding<Object, Object> binding = (OptionBinding<Object, Object>) read(OptionImpl.class, option, "binding");
                return binding.getValue(FRESH.get(now.getClass()));
            } catch (ReflectiveOperationException | RuntimeException e) {
                Gooseify.LOG.warn("No default for {}", option.getId(), e);
                return null;
            }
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
            return Math.clamp(at(option.getValue()), 0, count - 1);
        }

        /** Below 0 if it's none of them. */
        private int at(Object value) {
            if (value == null) return -1;
            return values == null ? Math.round(((Integer) value - min) / (float) step) : Arrays.asList(values).indexOf(value);
        }

        /** Which of them it has in a new install. Below 0 if there's no knowing. */
        public int start() {
            return start;
        }

        /** What a slider says next to it. */
        public String valueText() {
            return words((Integer) option.getValue());
        }

        /** The number a slider has at one of its values. Not a number if it only says a word there. */
        double number(int at) {
            return Numbers.in(words(min + at * step));
        }

        private String words(int value) {
            return Words.label(text(format.format(value)), Words.english()).replace("(s)", value == 1 ? "" : "s");
        }

        /** Whether changing it loads every texture again, which stops the game for a moment. */
        public boolean reloads() {
            return option.getFlags().contains(OptionFlag.REQUIRES_ASSET_RELOAD);
        }
    }

    public final List<Page> pages;
    /** Settings that video-settings.txt has no place for. */
    public final List<String> strangers = new ArrayList<>();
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
        List<VideoLayout.Page> layout = VideoLayout.load();
        Map<String, VideoLayout.Line> lines = new HashMap<>();
        for (VideoLayout.Page page : layout) for (VideoLayout.Group group : page.groups()) for (VideoLayout.Line line : group.lines()) lines.put(line.id(), line);

        // What the mods have, and by the id of our page what we have no place for.
        Map<String, Row> known = new HashMap<>();
        Map<String, List<Row>> strange = new LinkedHashMap<>();
        Map<String, String> titles = new LinkedHashMap<>();
        Map<String, Runnable> opens = new HashMap<>();
        for (OptionPage page : found) {
            String id = place(layout, page.getId());
            titles.putIfAbsent(id, Words.plain(text(page.getName())));
            for (OptionGroup group : page.getGroups()) {
                for (Option<?> option : group.getOptions()) {
                    Row row = new Row(option, lines);
                    rows.add(row);
                    if (lines.containsKey(row.id) && known.putIfAbsent(row.id, row) == null) continue;
                    strangers.add(row.id);
                    strange.computeIfAbsent(id, i -> new ArrayList<>()).add(row);
                }
            }
        }
        for (List<Tab<?>> tabs : new Extra(found).tabs().values()) {
            for (Tab<?> tab : tabs) {
                String id = place(layout, tab.id());
                titles.putIfAbsent(id, Words.plain(text(tab.title())));
                opens.putIfAbsent(id, () -> tab.onSelectFunction().get());
            }
        }

        List<Page> pages = new ArrayList<>();
        for (VideoLayout.Page page : layout) {
            List<Group> groups = new ArrayList<>();
            for (VideoLayout.Group group : page.groups()) {
                List<Row> mine = group.lines().stream().map(line -> known.get(line.id())).filter(Objects::nonNull).toList();
                if (!mine.isEmpty()) groups.add(new Group(group.title(), group.pairs() && mine.stream().allMatch(row -> row.kind == Kind.TOGGLE), mine));
            }
            if (strange.containsKey(page.id())) groups.add(new Group(groups.isEmpty() ? "" : "Other", false, strange.get(page.id())));
            if (!groups.isEmpty() || opens.containsKey(page.id())) pages.add(new Page(page.id(), page.title(), page.note(), groups, opens.get(page.id())));
            titles.remove(page.id());
        }
        titles.forEach((id, title) -> {
            List<Row> rows = strange.getOrDefault(id, List.of());
            if (!rows.isEmpty() || opens.containsKey(id)) pages.add(new Page(id, title, "", rows.isEmpty() ? List.of() : List.of(new Group("", false, rows)), opens.get(id)));
        });
        this.pages = List.copyOf(pages);
    }

    /** Which page of ours one of the mods' pages belongs to. Its own if there's none. */
    private static String place(List<VideoLayout.Page> layout, OptionIdentifier<Void> id) {
        for (VideoLayout.Page page : layout) if (page.also().contains(id.getPath())) return page.id();
        return id.getPath();
    }

    /** The setting with this id. Null if there's none, or if it can't be changed here. */
    Row find(String id) {
        for (Row row : rows) if (row.id.equals(id)) return row.available() ? row : null;
        return null;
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
