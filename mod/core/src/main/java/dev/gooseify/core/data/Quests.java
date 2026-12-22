package dev.gooseify.core.data;

import com.google.gson.JsonElement;
import dev.gooseify.core.Clock;
import dev.gooseify.core.net.Http;
import dev.gooseify.core.util.Json;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Your Bed Wars quests: Hypixel's public list, and your progress from the Session Stats lookup. */
public final class Quests {
    public enum Status { NOT_STARTED, ACTIVE, DONE }

    /** progress and target are summed over the quest's objectives. */
    public record Quest(String name, String description, boolean weekly, Status status, int progress, int target) {}

    /** status: why not ready. quests: dailies first, then weeklies, as Hypixel lists them. */
    public record View(boolean ready, String status, List<Quest> quests) {
        static final View NONE = new View(false, "", List.of());
    }

    private record Objective(String id, int target) {}
    private record Definition(String id, String name, String description, boolean weekly, List<Objective> objectives) {}

    private static final long TRY_AGAIN_SEC = 300;
    private static final ZoneId EASTERN = ZoneId.of("America/New_York");

    private final Clock clock;
    private final Http http;
    private List<Definition> definitions;
    private long triedAt;
    private volatile View view = View.NONE;

    public Quests(Clock clock, Http http) {
        this.clock = clock;
        this.http = http;
    }

    public View view() { return view; }

    /** player: Hypixel's "quests" object. Blocking: may fetch the quest list. */
    public synchronized void update(JsonElement player) {
        long now = clock.epochSeconds();
        if (definitions == null && now - triedAt >= TRY_AGAIN_SEC) {
            triedAt = now;
            definitions = load();
        }
        if (definitions == null) {
            view = new View(false, "couldn't load Hypixel's quest list", view.quests());
            return;
        }
        long daily = resetStartMs(false, clock.epochMillis()), weekly = resetStartMs(true, clock.epochMillis());
        view = new View(true, "", definitions.stream()
                .map(d -> progress(d, Json.get(player, d.id()), d.weekly() ? weekly : daily)).toList());
    }

    private List<Definition> load() {
        var reply = http.send(Http.Request.get("https://api.hypixel.net/v2/resources/quests", Map.of())); // public: no key
        JsonElement bedwars = Json.get(Json.get(Json.parse(reply.body()), "quests"), "bedwars");
        if (reply.status() != 200 || !bedwars.isJsonArray()) return null;
        List<Definition> out = new ArrayList<>();
        for (JsonElement q : Json.items(bedwars)) {
            if (!Json.str(q, "id").isEmpty()) out.add(definition(q));
        }
        out.sort(Comparator.comparing(Definition::weekly));
        return List.copyOf(out);
    }

    private static Definition definition(JsonElement q) {
        String id = Json.str(q, "id"), name = Json.str(q, "name").isEmpty() ? id : Json.str(q, "name");
        int colon = name.indexOf(": "); // "Daily Quest: First Win of the Day"
        boolean weekly = Json.items(Json.get(q, "requirements")).stream()
                .anyMatch(r -> Json.str(r, "type").equals("WeeklyResetQuestRequirement"));
        var objectives = Json.items(Json.get(q, "objectives")).stream()
                .map(o -> new Objective(Json.str(o, "id"), Json.integer(o, "integer", 1))).toList();
        return new Definition(id, colon < 0 ? name : name.substring(colon + 2), Json.str(q, "description"), weekly, objectives);
    }

    private static Quest progress(Definition d, JsonElement entry, long resetAt) {
        int target = d.objectives().stream().mapToInt(Objective::target).sum(), progress = 0;
        JsonElement active = Json.get(entry, "active");
        Status status = active.isJsonObject() ? Status.ACTIVE : Status.NOT_STARTED;
        for (Objective o : d.objectives()) {
            progress += (int) Math.min(Json.whole(Json.get(active, "objectives"), o.id()), o.target());
        }
        long last = Json.items(Json.get(entry, "completions")).stream().mapToLong(c -> Json.whole(c, "time")).max().orElse(0);
        if (last >= resetAt && status != Status.ACTIVE) {
            status = Status.DONE;
            progress = target;
        }
        return new Quest(d.name(), d.description(), d.weekly(), status, progress, target);
    }

    /** When the current day or week began: midnight Eastern; weeks start on Friday. */
    public static long resetStartMs(boolean weekly, long nowMs) {
        var date = Instant.ofEpochMilli(nowMs).atZone(EASTERN).toLocalDate();
        if (weekly) date = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.FRIDAY));
        return date.atStartOfDay(EASTERN).toInstant().toEpochMilli();
    }
}
