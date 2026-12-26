package dev.gooseify.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.gooseify.client.Gooseify;
import dev.gooseify.client.hud.HudModule;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.module.Modules;
import dev.gooseify.client.replay.Replays;
import dev.gooseify.client.setting.Setting;
import dev.gooseify.client.ui.Notices;
import dev.gooseify.core.stats.GameMode;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.DataFormatException;

/**
 * Settings and profiles, in config/gooseify. The client's own settings are in client.json; each profile holds every
 * module and where its HUD sits. Everything is written to a temporary file first, so a crash can't leave half a file.
 */
public final class Config {
    private static final int VERSION = Migration.VERSION;
    private static final long QUIET = 1500;  // save this long after the last change
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path ROOT = FabricLoader.getInstance().getConfigDir().resolve("gooseify");
    private static final Path PROFILES = ROOT.resolve("profiles");
    private static final Path CLIENT = ROOT.resolve("client.json");
    private static final String FIRST = "Default";
    private static final int HINTS = 3;
    private static final String OLD_CODE = "gooseify1:";  // up to beta 8, with everything in it
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "Gooseify settings");
        thread.setDaemon(true);
        return thread;
    });

    private static final ProfileSwitch BY_GAME = new ProfileSwitch();
    private static String profile = FIRST;
    private static int menuHints;
    private static boolean ready, loading;
    private static long changedAt;
    private static int changes;
    private static List<String> listed;
    private static long listedAt;

    private Config() {
    }

    // --- Saving ---

    /** Something changed; it's written once things have been quiet for a moment. */
    public static void changed() {
        changes++;
        if (ready) changedAt = System.currentTimeMillis();
    }

    /** Goes up with every change, for things that are worked out from settings. */
    public static int changes() {
        return changes;
    }

    /** In how many more games to say which key opens the menu. */
    public static int menuHints() {
        return menuHints;
    }

    public static void menuHints(int left) {
        if (left == menuHints) return;
        menuHints = left;
        changed();
    }

    /** Where the client keeps its files. */
    public static Path folder() {
        return ROOT;
    }

    public static void tick() {
        if (changedAt != 0 && System.currentTimeMillis() - changedAt > QUIET) saveSoon();
    }

    /** Writes on another thread if anything changed. */
    public static void saveSoon() {
        if (!ready || changedAt == 0) return;
        changedAt = 0;
        String client = GSON.toJson(clientJson()), modules = GSON.toJson(profileJson());
        Path file = file(profile);
        WRITER.execute(() -> {
            write(CLIENT, client);
            write(file, modules);
        });
    }

    /** Another file in the folder, for what isn't a setting. Null if there is none. */
    public static JsonObject read(String name) {
        return read(ROOT.resolve(name));
    }

    /** On another thread. */
    public static void write(String name, JsonObject json) {
        String text = GSON.toJson(json);
        WRITER.execute(() -> write(ROOT.resolve(name), text));
    }

    /** Writes what's left before the game closes. */
    public static void close() {
        saveSoon();
        WRITER.shutdown();
        try {
            if (!WRITER.awaitTermination(3, TimeUnit.SECONDS)) Gooseify.LOG.warn("Settings were still being saved when the game closed");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void write(Path file, String text) {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(temporary, text);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Gooseify.LOG.error("Can't save {}", file, e);
            Notices.show(Notices.Kind.BAD, "Your settings weren't saved", "Check that the disk has room");
        }
    }

    // --- Loading ---

    public static void load() {
        JsonObject client = read(CLIENT);
        if (client != null) {
            JsonElement name = client.get("profile");
            if (name != null && name.isJsonPrimitive()) profile = name.getAsString();
            loadSettings(Modules.GENERAL, object(client, "settings"), false);
            loadSettings(Replays.VIEWING, object(client, "viewing"), false);
            loadEverywhere(object(client, "everywhere"));
            // Someone from before there were hints has found the menu by now.
            JsonElement hints = client.get("menu-hints");
            if (hints != null && hints.isJsonPrimitive() && hints.getAsJsonPrimitive().isNumber()) menuHints = Math.clamp(hints.getAsInt(), 0, HINTS);
            JsonObject games = object(client, "game-profiles");
            for (GameMode game : GameMode.values()) {
                JsonElement wanted = games.get(game.id());
                if (wanted != null && wanted.isJsonPrimitive() && valid(wanted.getAsString())) BY_GAME.choose(game, wanted.getAsString());
            }
        } else {
            menuHints = HINTS;
        }
        if (!valid(profile)) profile = FIRST;
        JsonObject modules = read(file(profile));
        if (modules != null) loadModules(modules, false);
        ready = true;
        if (client == null || modules == null) changed();
    }

    /** Null if there's no file, or it can't be read: then it's kept aside and the player is told. */
    private static JsonObject read(Path file) {
        try {
            return new JsonParser().parse(Files.readString(file)).getAsJsonObject();
        } catch (NoSuchFileException e) {
            return null;
        } catch (Exception e) {
            Gooseify.LOG.error("Can't read {}", file, e);
            try {
                Files.move(file, file.resolveSibling(file.getFileName() + ".bad"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // Nothing more to try; it's about to be replaced by the defaults.
            }
            Notices.show(Notices.Kind.CAUTION, "Some settings couldn't be read", "Started fresh and kept the old file as .bad");
            return null;
        }
    }

    private static JsonObject clientJson() {
        JsonObject json = new JsonObject();
        json.addProperty("version", VERSION);
        json.addProperty("profile", BY_GAME.lasting(profile));
        json.addProperty("menu-hints", menuHints);
        JsonObject games = new JsonObject();
        for (GameMode game : GameMode.values()) if (BY_GAME.chosen(game) != null) games.addProperty(game.id(), BY_GAME.chosen(game));
        json.add("game-profiles", games);
        json.add("settings", saveSettings(Modules.GENERAL));
        json.add("viewing", saveSettings(Replays.VIEWING));
        json.add("everywhere", everywhereJson());
        return json;
    }

    private static JsonObject profileJson() {
        JsonObject modules = new JsonObject();
        for (Module module : Modules.all()) {
            JsonObject json = new JsonObject();
            json.addProperty("on", module.isOn());
            JsonObject settings = saveSettings(module);
            if (!settings.entrySet().isEmpty()) json.add("settings", settings);
            if (module instanceof HudModule hud) json.add("place", hud.savePlace());
            modules.add(module.id, json);
        }
        JsonObject json = new JsonObject();
        json.addProperty("version", VERSION);
        json.add("modules", modules);
        return json;
    }

    private static JsonObject saveSettings(Module module) {
        JsonObject json = new JsonObject();
        for (Setting<?> setting : module.settings()) if (!setting.isEverywhere()) json.add(setting.id, setting.save());
        return json;
    }

    /** The settings of mods that no profile changes. */
    private static JsonObject everywhereJson() {
        JsonObject json = new JsonObject();
        for (Module module : Modules.all()) {
            JsonObject settings = new JsonObject();
            for (Setting<?> setting : module.settings()) if (setting.isEverywhere()) settings.add(setting.id, setting.save());
            if (!settings.entrySet().isEmpty()) json.add(module.id, settings);
        }
        return json;
    }

    private static void loadEverywhere(JsonObject json) {
        for (Module module : Modules.all()) {
            JsonObject settings = object(json, module.id);
            for (Setting<?> setting : module.settings()) if (setting.isEverywhere()) load(module, setting, settings);
        }
    }

    /** What's under a name, or nothing if that isn't an object: files get edited by hand, and shared profiles by anyone. */
    private static JsonObject object(JsonObject json, String name) {
        JsonElement value = json.get(name);
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : new JsonObject();
    }

    /** From someone else, text is left out as it is when sharing: it can be a message the game sends, or a command. */
    private static void loadSettings(Module module, JsonObject json, boolean shared) {
        for (Setting<?> setting : module.settings()) {
            if (!setting.isEverywhere() && !(shared && setting.isPersonal())) load(module, setting, json);
        }
    }

    private static void load(Module module, Setting<?> setting, JsonObject json) {
        JsonElement value = json.get(setting.id);
        if (value == null) return;
        try {
            setting.load(value);
        } catch (RuntimeException e) {
            Gooseify.LOG.warn("Ignored the saved {} of {}: {}", setting.id, module.id, value);
        }
    }

    /** Whether settings are changing because a whole profile is loaded, and not by the player's hand. */
    public static boolean isLoading() {
        return loading;
    }

    private static void replace(JsonObject json, boolean shared) {
        loading = true;
        try {
            JsonObject everywhere = everywhereJson();
            Modules.all().forEach(Module::resetAll);
            loadEverywhere(everywhere);
            loadModules(json, shared);
        } finally {
            loading = false;
        }
    }

    private static void loadModules(JsonObject json, boolean shared) {
        try {
            Migration.profile(json);
        } catch (RuntimeException e) {
            Gooseify.LOG.warn("Took an old profile as it is: {}", e.toString());
        }
        JsonObject modules = object(json, "modules");
        for (Module module : Modules.all()) {
            JsonObject entry = object(modules, module.id);
            loadSettings(module, object(entry, "settings"), shared);
            try {
                if (module instanceof HudModule hud && entry.has("place")) hud.place.load(entry.getAsJsonObject("place"));
                if (entry.has("on")) module.setOn(entry.get("on").getAsBoolean());
            } catch (RuntimeException e) {
                Gooseify.LOG.warn("Ignored part of the saved {}: {}", module.id, e.toString());
            }
        }
    }

    // --- Profiles ---

    public static String profile() {
        return profile;
    }

    /** Names in alphabetical order, the current one included. Read from disk at most once a second. */
    public static List<String> profiles() {
        long now = System.currentTimeMillis();
        if (listed == null || now - listedAt > 1000) {
            listed = list();
            listedAt = now;
        }
        return listed;
    }

    private static List<String> list() {
        List<String> names = new ArrayList<>();
        try (Stream<Path> files = Files.list(PROFILES)) {
            files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".json")).map(f -> f.substring(0, f.length() - 5)).forEach(names::add);
        } catch (IOException e) {
            // No folder yet: only the current one exists.
        }
        if (!names.contains(profile)) names.add(profile);
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    /** Letters, numbers, spaces and a few marks, so a name is always a safe file name on every system. */
    public static boolean valid(String name) {
        return name.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} _+()'-]{0,31}") && !name.endsWith(" ")
                && !name.toLowerCase(Locale.ROOT).matches("con|prn|aux|nul|com\\d|lpt\\d");
    }

    public static boolean exists(String name) {
        return profiles().stream().anyMatch(name::equalsIgnoreCase);
    }

    public static void switchTo(String name) {
        if (name.equals(profile) || !valid(name)) return;
        flush();
        profile = name;
        JsonObject json = read(file(name));
        replace(json == null ? new JsonObject() : json, false);
        changed();
    }

    /** The profile a game changes to, or null if it doesn't. */
    public static String profileFor(GameMode game) {
        return BY_GAME.chosen(game);
    }

    public static void profileFor(GameMode game, String name) {
        BY_GAME.choose(game, name);
        changed();
    }

    /** Whether it matters which game is being played. */
    public static boolean switchesByGame() {
        return BY_GAME.any();
    }

    /** The player is in this game now, or null for anywhere else. */
    public static void playing(GameMode game) {
        String next = BY_GAME.next(game, profile);
        if (next == null || !profiles().contains(next)) return;
        switchTo(next);
        // The world came before the profile, whose mods still have to hear of it.
        Modules.worldChanged();
    }

    /** A new profile with everything as it is now. */
    public static void saveAs(String name) {
        if (!valid(name) || exists(name)) return;
        flush();
        profile = name;
        changed();
        saveSoon();
        flush();
    }

    public static void rename(String name) {
        if (!valid(name) || exists(name)) return;
        flush();
        Path old = file(profile);
        BY_GAME.renamed(profile, name);
        profile = name;
        changed();
        saveSoon();
        WRITER.execute(() -> {
            // If the new file couldn't be written, the old one is all there is.
            if (!Files.exists(file(name))) return;
            try {
                Files.deleteIfExists(old);
            } catch (IOException e) {
                Gooseify.LOG.warn("Can't remove the old profile file {}", old, e);
            }
        });
        flush();
    }

    /** Any but the current one. */
    public static void delete(String name) {
        if (name.equals(profile) || !valid(name)) return;
        BY_GAME.deleted(name);
        changed();
        WRITER.execute(() -> {
            try {
                Files.deleteIfExists(file(name));
            } catch (IOException e) {
                Gooseify.LOG.warn("Can't delete the profile {}", name, e);
            }
        });
        flush();
    }

    /** Waits for the writer, so the files on disk are what the menu is about to list. */
    private static void flush() {
        saveSoon();
        try {
            WRITER.submit(() -> {
            }).get(2, TimeUnit.SECONDS);
        } catch (Exception e) {
            Gooseify.LOG.warn("Settings are slow to save", e);
        }
        listed = null;
    }

    /** The current profile as text to send to a friend. Holds no keys, names or addresses: only module settings. */
    public static String share() {
        JsonObject modules = new JsonObject();
        for (Module module : Modules.all()) {
            JsonObject json = new JsonObject(), settings = new JsonObject();
            for (Setting<?> setting : module.settings()) {
                if (!setting.isInitial() && !setting.isPersonal() && !setting.isEverywhere()) settings.add(setting.id, setting.save());
            }
            if (module.isOn() != module.isInitiallyOn()) json.addProperty("on", module.isOn());
            if (module instanceof HudModule hud && hud.isMoved()) json.add("place", hud.savePlace());
            json.add("settings", settings);
            modules.add(module.id, json);
        }
        return ShareCode.write(VERSION, modules);
    }

    /** Makes a new profile from shared text. Returns null if it worked, otherwise what's wrong. */
    public static String importShared(String text, String name) {
        JsonObject json;
        try {
            json = text.strip().startsWith(OLD_CODE) ? old(text.strip()) : ShareCode.read(text);
        } catch (Exception e) {
            return "That profile is damaged. Ask for it again";
        }
        if (json == null) return "The clipboard doesn't hold a Gooseify profile";
        String free = name;
        for (int i = 2; exists(free); i++) free = name + " " + i;
        flush();
        profile = free;
        replace(json, true);
        changed();
        flush();
        return null;
    }

    private static JsonObject old(String code) throws DataFormatException {
        byte[] raw = Packer.inflate(Base64.getUrlDecoder().decode(code.substring(OLD_CODE.length())), 1 << 20);
        JsonObject json = new JsonParser().parse(new String(raw, StandardCharsets.UTF_8)).getAsJsonObject();
        json.getAsJsonObject("modules").entrySet();
        return json;
    }

    private static Path file(String name) {
        return PROFILES.resolve(name + ".json");
    }
}
