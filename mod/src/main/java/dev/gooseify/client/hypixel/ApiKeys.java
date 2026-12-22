package dev.gooseify.client.hypixel;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.gooseify.client.Gooseify;
import dev.gooseify.client.config.Config;
import dev.gooseify.client.ui.Notices;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Base64;
import java.util.EnumMap;
import java.util.Map;

/**
 * The player's own keys for Hypixel and the tag services. They're in a file of their own, never in a profile, so
 * sharing one can't give them away. Windows encrypts them; elsewhere only the player's account can open the file.
 */
public final class ApiKeys {
    public enum Service {
        HYPIXEL("Hypixel", "Player stats", "developer.hypixel.net"),
        URCHIN("Urchin", "Cheater and sniper tags, monthly FKDR", "urchin.gg"),
        XADIA("Xadia", "Public cheater reports", ""),
        WATCHER("Watcher", "Cheater tags", ""),
        BORDIC("Bordic", "Ping and hidden winstreaks", "");

        public final String title, about, site;

        Service(String title, String about, String site) {
            this.title = title;
            this.about = about;
            this.site = site;
        }

        String id() {
            return title.toLowerCase(java.util.Locale.ROOT);
        }
    }

    private static final Path FILE = Config.folder().resolve("keys.json");
    private static final Map<Service, String> KEYS = new EnumMap<>(Service.class);
    private static int saved;

    private ApiKeys() {
    }

    public static String get(Service service) {
        return KEYS.getOrDefault(service, "");
    }

    /** Goes up with every save, so a refused key is tried again. */
    static int saves() {
        return saved;
    }

    public static void set(Service service, String key) {
        KEYS.put(service, key.strip());
        saved++;
        Config.changed();
        save();
    }

    static void load() {
        try {
            JsonObject json = new JsonParser().parse(Files.readString(FILE)).getAsJsonObject();
            boolean locked = json.has("encrypted") && json.get("encrypted").getAsBoolean();
            for (Service service : Service.values()) {
                if (!json.has(service.id())) continue;
                byte[] bytes = Base64.getDecoder().decode(json.get(service.id()).getAsString());
                KEYS.put(service, new String(locked ? Dpapi.unprotect(bytes) : bytes, StandardCharsets.UTF_8));
            }
        } catch (NoSuchFileException e) {
            // None entered yet.
        } catch (Exception e) {
            // Never log what was in it.
            Gooseify.LOG.warn("The saved API keys can't be read ({})", e.getClass().getSimpleName());
            Notices.show(Notices.Kind.CAUTION, "Your API keys can't be read", "Enter them again in the menu, under Stats");
        }
    }

    private static void save() {
        try {
            JsonObject json = new JsonObject();
            boolean lock = Dpapi.available();
            json.addProperty("encrypted", lock);
            for (var entry : KEYS.entrySet()) {
                if (entry.getValue().isEmpty()) continue;
                byte[] bytes = entry.getValue().getBytes(StandardCharsets.UTF_8);
                json.addProperty(entry.getKey().id(), Base64.getEncoder().encodeToString(lock ? Dpapi.protect(bytes) : bytes));
            }
            Files.createDirectories(FILE.getParent());
            Path temporary = FILE.resolveSibling("keys.json.tmp");
            Files.deleteIfExists(temporary);
            if (!lock) Files.createFile(temporary, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            Files.writeString(temporary, json.toString());
            Files.move(temporary, FILE, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            Gooseify.LOG.warn("The API keys can't be saved ({})", e.getClass().getSimpleName());
            Notices.show(Notices.Kind.BAD, "Your API key wasn't saved", "It works until you close the game");
        }
    }
}
