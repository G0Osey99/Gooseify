package dev.gooseify.core.data;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.gooseify.core.parse.Generators;
import dev.gooseify.core.util.Json;
import dev.gooseify.core.util.Store;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Executor;

/**
 * When diamonds and emeralds spawn in a Bed Wars game, by its clock. They run on the same timetable in every game with as many
 * teams, so this knows it before you've seen a generator. It starts from the times players have published, and what a generator
 * says when you're beside one corrects them, for that game and every later one.
 */
public final class GeneratorTimes {
    private static final String FILE = "generators.json";
    /** When each kind goes up to tier II and III, in seconds. */
    private static final int[] DIAMOND_UP = {360, 1080}, EMERALD_UP = {720, 1440};
    private static final int LONGEST = 120;

    /** every: seconds between spawns, 0 if not measured. at: a moment one spawned, -1 if not seen. */
    private record Known(int every, int at) {
        static final Known NOTHING = new Known(0, -1);
    }

    /** What a generator said last, to see it start over. again: the interval that gave, which counts once it's seen twice. */
    private static final class Last {
        int seconds = -1, again;
        long at;
    }

    private final Store store;
    private final Executor executor;
    private final Map<String, Known> known = new HashMap<>();
    private final Last diamond = new Last(), emerald = new Last();

    public GeneratorTimes(Store store, Executor executor) {
        this.store = store;
        this.executor = executor;
        executor.execute(this::load);
    }

    private void load() {
        var read = store.read(FILE);
        if (read.result() != Store.Result.OK) return;
        JsonElement saved = Json.parse(read.text());
        if (saved == null || !saved.isJsonObject()) return;
        synchronized (this) {
            for (var entry : saved.getAsJsonObject().entrySet()) {
                int every = Json.integer(entry.getValue(), "every", 0), at = Json.integer(entry.getValue(), "at", -1);
                if (every >= 0 && every <= LONGEST && at >= -1) known.putIfAbsent(entry.getKey(), new Known(every, at));
            }
        }
    }

    /** gameTime: seconds since the start, -1 unknown. */
    public synchronized Generators.Scheduled next(boolean diamond, int teams, int gameTime) {
        if (gameTime < 0) return Generators.Scheduled.UNKNOWN;
        int tier = tier(diamond, gameTime);
        int spawn = 0;
        boolean seen = false;
        // From the start of the game, tier by tier. A spawn that's on its way when the tier goes up still comes when it would have.
        for (int t = 1; t <= tier; t++) {
            int every = every(diamond, teams, t), from = t == 1 ? 1 : up(diamond)[t - 2], at = known(diamond, teams, t).at();
            seen = at >= 0;
            if (seen) spawn = from + Math.floorMod(at - from, every);
            else if (t == 1) spawn = every;
            // As generators count: from the full time, at the moment one spawns, down to 1.
            int until = t == tier ? gameTime + 1 : up(diamond)[t - 1];
            if (spawn < until) spawn += Math.ceilDiv(until - spawn, every) * every;
        }
        return new Generators.Scheduled(spawn - gameTime, every(diamond, teams, tier), seen);
    }

    /** A generator said how many seconds are left. now: any clock, in milliseconds. */
    public void saw(boolean diamond, int teams, int gameTime, int seconds, long now) {
        if (gameTime < 0 || seconds < 0 || seconds > LONGEST) return;
        // The game's clock and the generators don't change tier in the very same moment.
        for (int up : up(diamond)) if (Math.abs(gameTime - up) <= 2) return;
        String text;
        synchronized (this) {
            int tier = tier(diamond, gameTime);
            Known before = known(diamond, teams, tier);
            int measured = measure(diamond ? this.diamond : this.emerald, seconds, now);
            int every = measured > 0 ? measured : before.every(), spawn = gameTime + seconds, at = spawn;
            if (before.at() >= 0 && every == before.every()) {
                int cycle = every(diamond, teams, tier), off = Math.floorMod(spawn - before.at(), cycle);
                if (off <= 1 || off == cycle - 1) at = before.at(); // both clocks only show whole seconds
            }
            Known after = new Known(every, at);
            if (after.equals(before)) return;
            known.put(key(diamond, teams, tier), after);
            JsonObject json = new JsonObject();
            new TreeMap<>(known).forEach((key, value) -> json.add(key, Json.object("every", value.every(), "at", value.at())));
            text = json.toString();
        }
        executor.execute(() -> store.write(FILE, text));
    }

    // The seconds between spawns, if the countdown just started over for the second time with the same result. 0 otherwise.
    private static int measure(Last last, int seconds, long now) {
        int every = 0;
        if (last.seconds >= 0 && last.seconds <= 1 && seconds > last.seconds + 2 && now - last.at < 1000) {
            int measured = seconds - last.seconds + 1;
            if (measured == last.again) every = measured;
            last.again = measured;
        }
        last.seconds = seconds;
        last.at = now;
        return every;
    }

    private int every(boolean diamond, int teams, int tier) {
        int measured = known(diamond, teams, tier).every();
        return measured > 0 ? measured : Generators.interval(diamond, tier, teams <= 4);
    }

    private Known known(boolean diamond, int teams, int tier) {
        return known.getOrDefault(key(diamond, teams, tier), Known.NOTHING);
    }

    private static String key(boolean diamond, int teams, int tier) {
        return (diamond ? "diamond " : "emerald ") + tier + ", " + teams + " teams";
    }

    private static int[] up(boolean diamond) { return diamond ? DIAMOND_UP : EMERALD_UP; }

    private static int tier(boolean diamond, int gameTime) {
        int[] up = up(diamond);
        return gameTime >= up[1] ? 3 : gameTime >= up[0] ? 2 : 1;
    }
}
