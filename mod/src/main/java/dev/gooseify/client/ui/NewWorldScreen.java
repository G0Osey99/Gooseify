package dev.gooseify.client.ui;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.util.Keys;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.menu.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.menu.world.CustomizeFlatWorldScreen;
import net.minecraft.client.gui.screen.menu.world.CustomizeWorldScreen;
import net.minecraft.client.gui.screen.menu.world.SelectWorldScreen;
import net.minecraft.world.WorldData;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldSettings.GameMode;
import net.minecraft.world.gen.WorldGeneratorType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** Everything Minecraft asks about a new world, on one page. */
public final class NewWorldScreen extends FullScreen {
    private static final String[] MODES = {"survival", "creative", "hardcore"};

    private String name = Words.of("selectWorld.newWorld"), seed = "";
    private int mode;
    private WorldGeneratorType type = WorldGeneratorType.DEFAULT;
    private String custom = "";
    private boolean structures = true, chest, cheats, cheatsPicked;
    private boolean shown;

    /** Filled in like this world, or null for a fresh one. */
    NewWorldScreen(WorldData like) {
        if (like == null) return;
        name = Words.say("selectWorld.newWorld.copyOf", like.getName());
        seed = String.valueOf(like.getSeed());
        type = like.getGeneratorType();
        custom = like.getGeneratorOptions();
        structures = like.allowStructures();
        cheats = like.allowCommands();
        cheatsPicked = true;
        mode = like.isHardcore() ? 2 : like.getDefaultGamemode().isCreative() ? 1 : 0;
    }

    @Override
    protected String title() {
        return Words.of("selectWorld.create");
    }

    @Override
    protected void close() {
        minecraft.openScreen(new SelectWorldScreen(null));
    }

    /** The name is ready to type over, but that's no reason to need Escape twice. */
    @Override
    protected void keyPressed(char character, int key) {
        if (key == Keys.ESCAPE && !ui.popupOpen()) close();
        else super.keyPressed(character, key);
    }

    @Override
    protected void actions(Ui ui, float right, float mid) {
        String make = Words.english() ? "Create world" : Words.of("selectWorld.create");
        float w = ui.buttonWidth(make, Icons.PLUS) + 12;
        if (ui.button("create", make, Icons.PLUS, right - w, mid - 19, w, 38, Ui.Style.ACCENT, !name.isBlank())) later(this::create);
    }

    @Override
    protected void content(Ui ui, float x, float y, float w, float h) {
        if (!shown) {
            shown = true;
            ui.focusAll("new+name");
        }
        boolean debug = type == WorldGeneratorType.DEBUG_ALL_BLOCK_STATES, hardcore = mode == 2;
        ui.beginScroll("new", x, y, w + 14, h);
        float at = y;
        at += Card.heading(ui, Words.of("selectWorld.enterName"), x, at);
        name = ui.field("new+name", name, Words.of("selectWorld.newWorld"), Icons.EARTH, x, at, w, 40, 64);
        at += 40 + 18;

        at += Card.heading(ui, Words.of("selectWorld.gameMode"), x, at);
        String[] modes = Arrays.stream(MODES).map(each -> Words.of("selectWorld.gameMode." + each)).toArray(String[]::new);
        ui.enable(!debug);
        int next = ui.segments("new+mode", modes, mode, x, at, w);
        ui.enable(true);
        if (next != mode) {
            mode = next;
            if (!cheatsPicked) cheats = mode == 1;
        }
        String about = debug ? Words.say("selectWorld.gameMode.spectator.line1")
                : Words.say("selectWorld.gameMode." + MODES[mode] + ".line1") + " " + Words.say("selectWorld.gameMode." + MODES[mode] + ".line2");
        ui.c.text(about, x + 2, at + 44, 13, Theme.SOFT);
        at += 74;

        List<WorldGeneratorType> types = new ArrayList<>();
        for (WorldGeneratorType each : WorldGeneratorType.BY_ID) {
            // Minecraft hides its debug world behind Shift, too.
            if (each != null && each.isVisible() && (each != WorldGeneratorType.DEBUG_ALL_BLOCK_STATES || each == type || Screen.isShiftDown())) types.add(each);
        }
        if (!types.contains(type)) types.addFirst(type);
        String[] labels = types.stream().map(each -> Words.of(each.getTranslationKey())).toArray(String[]::new);
        String info = type.hasInfo() ? Words.say(type.getInfoTranslationKey()) : "";
        boolean customises = type == WorldGeneratorType.FLAT || type == WorldGeneratorType.CUSTOMIZED;
        List<Card.Row> world = new ArrayList<>();
        world.add(new Card.Row("new+seed", Words.english() ? "Seed" : Words.of("selectWorld.enterSeed"), Words.say("selectWorld.seedInfo"), 300,
                (right, mid) -> seed = ui.field("new+seed", seed, Words.english() ? "Random" : "", (char) 0, right - 300, mid - 17, 300, 34, 64)).when(!debug));
        world.add(Card.choice(ui, "new+type", Words.of("selectWorld.mapType"), info, labels, types.indexOf(type), i -> {
            type = types.get(i);
            custom = "";
        }));
        if (customises) world.add(Card.button(ui, "new+custom", Words.english() ? "Layout" : Words.of(type.getTranslationKey()), "", Words.of("selectWorld.customizeType"), this::customise));
        if (!debug && type != WorldGeneratorType.CUSTOMIZED) {
            world.add(Card.toggle(ui, "new+structures", Words.of("selectWorld.mapFeatures"), Words.english() ? "Villages, dungeons and the like" : Words.say("selectWorld.mapFeatures.info"), structures, on -> structures = on));
        }
        at += Card.draw(ui, world, x, at, w) + 14;
        if (!debug) {
            at += Card.draw(ui, List.of(
                    Card.toggle(ui, "new+cheats", Words.of("selectWorld.allowCommands"), Words.say("selectWorld.allowCommands.info"), cheats && !hardcore, on -> {
                        cheats = on;
                        cheatsPicked = true;
                    }).when(!hardcore),
                    Card.toggle(ui, "new+chest", Words.of("selectWorld.bonusItems"), Words.english() ? "A few tools and some food to start with" : "", chest && !hardcore, on -> chest = on).when(!hardcore)), x, at, w);
        }
        ui.endScroll("new", x, y, w + 14, h, at - y + 24);
        if (ui.entered() && !name.isBlank()) later(this::create);
    }

    private void create() {
        boolean debug = type == WorldGeneratorType.DEBUG_ALL_BLOCK_STATES, hardcore = mode == 2;
        GameMode start = debug ? GameMode.SPECTATOR : mode == 1 ? GameMode.CREATIVE : GameMode.SURVIVAL;
        WorldSettings settings = new WorldSettings(seed(seed), start, structures, hardcore && !debug, type).setGeneratorOptions(custom);
        if (chest && !hardcore) settings.enableBonusChest();
        if (cheats && !hardcore) settings.enableCommands();
        String folder = CreateWorldScreen.getWorldSaveName(minecraft.getWorldStorageSource(), folder(name));
        minecraft.openScreen(null);
        minecraft.startGame(folder, name.strip(), settings);
    }

    /** What Minecraft makes of the same words, so a seed from somewhere else gives the same world. */
    static long seed(String text) {
        long random = new Random().nextLong();
        if (text.isEmpty()) return random;
        try {
            long number = Long.parseLong(text);
            return number == 0 ? random : number;
        } catch (NumberFormatException e) {
            return text.hashCode();
        }
    }

    static String folder(String name) {
        String folder = name.strip();
        for (char bad : SharedConstants.INVALID_FILE_CHARS) folder = folder.replace(bad, '_');
        return folder.isEmpty() ? "World" : folder;
    }

    private void customise() {
        Carrier carrier = new Carrier(this);
        carrier.generatorOptions = custom;
        minecraft.openScreen(type == WorldGeneratorType.FLAT ? new CustomizeFlatWorldScreen(carrier, custom) : new CustomizeWorldScreen(carrier, custom));
    }

    /** Minecraft's screens for a flat or customised world bring what was picked back to its own screen. This takes it to ours. */
    static final class Carrier extends CreateWorldScreen {
        private final NewWorldScreen ours;

        Carrier(NewWorldScreen ours) {
            super(null);
            this.ours = ours;
        }

        Screen delivered() {
            ours.custom = generatorOptions;
            return ours;
        }
    }
}
