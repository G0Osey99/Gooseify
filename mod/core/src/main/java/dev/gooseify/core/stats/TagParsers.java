package dev.gooseify.core.stats;

import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import dev.gooseify.core.util.Json;
import dev.gooseify.core.util.Text;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Each blacklist service's reply as tags. An empty Optional: the reply isn't what the service documents, which is
 * "couldn't check", not "no tags".
 */
final class TagParsers {
    private static final int RED = 0xFF5555, ORANGE = 0xFFAA00, YELLOW = 0xFFFF55, GREEN = 0x55FF55, GREY = 0xAAAAAA;

    private TagParsers() {}

    static String undash(String uuid) {
        return Text.lower(uuid.replace("-", ""));
    }

    // "blatant_cheater" -> "BC"
    private static String initials(String type) {
        StringBuilder out = new StringBuilder();
        for (String word : type.split("[_ -]+")) if (!word.isEmpty()) out.append(Character.toUpperCase(word.charAt(0)));
        return out.isEmpty() ? "?" : out.toString();
    }

    private static String label(String type) {
        String s = type.replace('_', ' ');
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static int colorFor(String type) {
        if (type.contains("cheat") || type.contains("hack") || type.contains("blatant") || type.contains("closet")) return RED;
        if (type.contains("snip")) return ORANGE;
        return type.contains("caution") || type.contains("risk") ? YELLOW : GREY;
    }

    private static int hex(String s, int fallback) {
        return s.matches("#[0-9a-fA-F]{6}") ? Integer.parseInt(s.substring(1), 16) : fallback;
    }

    /** POST /v3/players; players without tags may be missing. Keys: undashed, lower case. */
    static Optional<Map<String, List<Tag>>> urchin(JsonElement reply) {
        JsonElement players = Json.get(reply, "players");
        if (!players.isJsonObject()) return Optional.empty();
        Map<String, List<Tag>> out = new HashMap<>();
        for (var entry : players.getAsJsonObject().entrySet()) {
            if (!entry.getValue().isJsonArray()) return Optional.empty();
            List<Tag> tags = out.computeIfAbsent(undash(entry.getKey()), k -> new ArrayList<>());
            for (JsonElement t : Json.items(entry.getValue())) {
                String type = Json.str(t, "tag_type");
                if (type.isEmpty()) continue;
                // CC is a closet cheater, so a confirmed one is CH.
                String shortText = type.equals("confirmed_cheater") ? "CH" : initials(type);
                boolean info = type.equals("replays_needed") || type.equals("info"); // not an accusation
                tags.add(new Tag("Urchin", shortText, label(type), Json.str(t, "reason"), colorFor(type), true, info, "", ""));
            }
        }
        return Optional.of(out);
    }

    /** POST /v1/players. */
    static Optional<Map<String, List<Tag>>> xadia(JsonElement reply) {
        JsonElement results = Json.get(reply, "results");
        if (!results.isJsonArray()) return Optional.empty();
        Map<String, List<Tag>> out = new HashMap<>();
        for (JsonElement r : Json.items(results)) {
            String uuid = Json.str(r, "uuid").isEmpty() ? Json.str(r, "query") : Json.str(r, "uuid");
            if (uuid.isEmpty()) return Optional.empty();
            List<Tag> tags = out.computeIfAbsent(undash(uuid), k -> new ArrayList<>());
            for (JsonElement t : Json.items(Json.get(r, "tags"))) {
                if (!Json.str(t, "type").isEmpty()) tags.add(xadiaTag(t, Json.str(t, "type")));
            }
        }
        return Optional.of(out);
    }

    private static Tag xadiaTag(JsonElement t, String type) {
        String shortText = type.equals("legit_sniper") ? "LS" : initials(type);
        String label = Json.str(t, "label").isEmpty() ? label(type) : Json.str(t, "label");
        // Anything but false counts as verified: null means the type has no voting.
        return new Tag("Xadia", shortText, label, Json.str(t, "reason"), hex(Json.str(t, "color"), colorFor(type)),
                Json.bool(t, "verified", true), false, "", "");
    }

    /** One tag for each thing they're listed for. An entry about someone else doesn't count. */
    static Optional<List<Tag>> watcher(JsonElement reply, String uuid) {
        JsonElement listed = Json.get(reply, "blacklisted");
        if (!Json.isBoolean(listed)) return Optional.empty();
        if (!listed.getAsBoolean()) return Optional.of(List.of());
        JsonElement entry = Json.get(reply, "entry");
        if (!entry.isJsonObject()) return Optional.empty();
        String whose = undash(Json.str(entry, "uuid"));
        if (!whose.isEmpty() && !whose.equals(undash(uuid))) return Optional.of(List.of());
        // Entries with no status at all are the staff's own records.
        List<String> status = strings(entry, "status");
        boolean verified = status.isEmpty() || status.stream().anyMatch(s -> s.equals("confirmed") || s.equals("evidenced"));
        String shown = Json.str(entry, "tag_display").replaceAll("[\\[\\] ]", "");
        List<String> types = strings(entry, "type");
        if (types.isEmpty()) types = List.of(shown.equals("BC") ? "blatant" : shown.equals("CC") ? "closet" : "");
        String detail = Json.str(entry, "detail");
        String reason = detail.isEmpty() ? String.join(", ", strings(entry, "cheats")) : detail;
        return Optional.of(types.stream().map(type -> watcherTag(type, shown, reason, verified)).toList());
    }

    private static Tag watcherTag(String type, String shown, String reason, boolean verified) {
        String shortText = switch (type) {
            case "blatant" -> "BC";
            case "closet" -> "CC";
            case "" -> shown.isEmpty() ? "W" : Text.cut(shown, 6);
            default -> initials(type);
        };
        String label = switch (type) {
            case "blatant" -> "Blatant cheater";
            case "closet" -> "Closet cheater";
            case "" -> "Blacklisted";
            default -> label(type);
        };
        int color = type.equals("annoying") ? YELLOW : type.equals("sniper") ? ORANGE : RED;
        return new Tag("Watcher", shortText, label, reason, color, verified, false, "", "");
    }

    private static List<String> strings(JsonElement o, String key) {
        JsonElement v = Json.get(o, key);
        if (Json.isString(v)) return List.of(v.getAsString());
        return Json.items(v).stream().filter(Json::isString).map(JsonElement::getAsString).toList();
    }

    /** Cubelify's format. Ping and language tags are dropped; safelist and playtime gap are information. */
    static Optional<List<Tag>> bordic(JsonElement reply) {
        JsonElement tags = Json.get(reply, "tags");
        if (!tags.isJsonArray()) return Optional.empty();
        List<Tag> out = new ArrayList<>();
        for (JsonElement t : Json.items(tags)) if (t.isJsonObject()) bordicTag(t).ifPresent(out::add);
        return Optional.of(out);
    }

    private static Optional<Tag> bordicTag(JsonElement t) {
        String text = Json.str(t, "text").isEmpty() ? iconLetter(Json.str(t, "icon")) : Json.str(t, "text");
        String tip = Json.str(t, "tooltip").isEmpty() ? text : Json.str(t, "tooltip");
        String shortText = Text.cut(text, 12);
        if (shortText.matches("\\d+ms") || tip.startsWith("\u00b1") || tip.startsWith("Alternative language")) return Optional.empty();
        if (tip.startsWith("Safelisted") || shortText.equals("SL")) {
            return Optional.of(new Tag("Bordic", shortText, tip, "", GREEN, true, true, "", "Safelisted"));
        }
        if (tip.startsWith("Playtime gap")) {
            return Optional.of(new Tag("Bordic", shortText, tip, "", ORANGE, true, true, "19d",
                    "Playtime gap, how long the account was away"));
        }
        JsonElement color = Json.get(t, "color");
        int rgb = Json.isNumber(color) ? (int) color.getAsDouble() & 0xFFFFFF : GREY;
        return Optional.of(Tag.of("Bordic", shortText, tip, "", rgb));
    }

    // No text: "mdi-alpha-s-circle" -> "S", "mdi-account-alert" -> "A".
    private static String iconLetter(String icon) {
        String name = icon.startsWith("mdi-") ? icon.substring(4) : icon;
        if (name.startsWith("alpha-") && name.length() > 6) return name.substring(6, 7).toUpperCase(java.util.Locale.ROOT);
        return name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
    }

    /**
     * Urchin's monthly session is a diff of the player's Hypixel data. Empty: not in it (unchanged). JsonNull: there but
     * unusable (the field appeared during the month).
     */
    static Optional<JsonElement> findDelta(JsonElement node, String key) {
        if (!node.isJsonObject()) return Optional.empty();
        for (var entry : node.getAsJsonObject().entrySet()) {
            JsonElement v = entry.getValue();
            if (entry.getKey().equals(key)) return Optional.of(delta(v));
            var deeper = findDelta(v, key);
            if (deeper.isPresent()) return deeper;
        }
        return Optional.empty();
    }

    private static JsonElement delta(JsonElement v) {
        if (Json.isNumber(v)) return v;
        JsonElement old = Json.get(v, "old"), now = Json.get(v, "new");
        if (!Json.isNumber(old) || !Json.isNumber(now)) return JsonNull.INSTANCE;
        return Json.element(now.getAsLong() - old.getAsLong());
    }
}
