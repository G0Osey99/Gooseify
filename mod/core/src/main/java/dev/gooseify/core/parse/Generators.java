package dev.gooseify.core.parse;

import dev.gooseify.core.util.Text;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Diamond and emerald generator timers, from the floating text above each. The server only sends it nearby, so away
 * from a generator the timer counts on from the last reading, and before the first one it goes by the usual timetable.
 */
public final class Generators {
    /** A named armour stand. */
    public record FloatingText(double x, double z, String text) {}

    /**
     * count: generators of the kind in range. seconds: the soonest spawn, -1 unknown. tier: "I" to "III" or "".
     * estimated: counted on from when it was last seen, or by the timetable.
     */
    public record Generator(int count, int seconds, String tier, boolean estimated) {
        public static final Generator NONE = new Generator(0, -1, "", false);
    }

    /** What the usual timetable says. seconds: until the next spawn, -1 unknown. every: between spawns. seen: from a generator, not a guess. */
    public record Scheduled(int seconds, int every, boolean seen) {
        public static final Scheduled UNKNOWN = new Scheduled(-1, 0, false);
    }

    public record Reading(Generator diamond, Generator emerald) {}

    private static final Pattern SPAWNS = Pattern.compile("Spawns in\\D*(\\d{1,4})");
    private static final String[] TIERS = {"", "I", "II", "III"};

    private Generators() {}

    public static Reading read(List<FloatingText> texts) {
        List<FloatingText> plain = texts.stream()
                .map(t -> new FloatingText(t.x(), t.z(), Text.stripColors(t.text())))
                .filter(t -> !t.text().isEmpty() && t.text().length() < 40)
                .toList();
        return new Reading(read(plain, "Diamond"), read(plain, "Emerald"));
    }

    private static Generator read(List<FloatingText> texts, String kind) {
        int count = 0, seconds = -1;
        String tier = "";
        for (FloatingText timer : texts) {
            Matcher m = SPAWNS.matcher(timer.text());
            if (!m.find() || !kindAt(texts, timer).equals(kind)) continue;
            ++count;
            int left = Integer.parseInt(m.group(1));
            if (seconds < 0 || left < seconds) seconds = left;
            for (FloatingText t : texts) {
                if (sameSpot(t, timer) && t.text().contains("Tier ")) tier = t.text().substring(t.text().indexOf("Tier ") + 5);
            }
        }
        return new Generator(count, seconds, tier, false);
    }

    // What kind of generator a timer belongs to: the first name label on the same spot.
    private static String kindAt(List<FloatingText> texts, FloatingText timer) {
        for (FloatingText t : texts) {
            String s = t.text();
            if (s.length() > 20 || s.contains("Spawns in") || s.contains("Tier ") || !sameSpot(t, timer)) continue;
            if (s.contains("Diamond")) return "Diamond";
            if (s.contains("Emerald")) return "Emerald";
        }
        return "";
    }

    private static boolean sameSpot(FloatingText a, FloatingText b) {
        return Math.abs(a.x() - b.x()) < 1.5 && Math.abs(a.z() - b.z()) < 1.5;
    }

    /** Seconds between spawns. */
    public static int interval(boolean diamond, int tier, boolean fourTeams) {
        int[] times = diamond ? new int[] {30, 23, 12} : fourTeams ? new int[] {55, 40, 27} : new int[] {65, 50, 35};
        return times[Math.clamp(tier, 1, 3) - 1];
    }

    private static int interval(boolean diamond, String tier, boolean fourTeams) { return interval(diamond, tier.length(), fourTeams); }

    /** One kind's timer, remembered between readings. */
    public static final class Clock {
        private final boolean diamond;
        private int seconds = -1, interval, usual;
        private long at;
        private String tier = "";

        public Clock(boolean diamond) {
            this.diamond = diamond;
        }

        public void reset() {
            seconds = -1;
            interval = usual = 0;
            at = 0;
            tier = "";
        }

        /** read: this moment's floating text. sidebarTier: 1 to 3, 0 unknown. */
        public Generator update(Generator read, int sidebarTier, boolean fourTeams, long now, Scheduled scheduled) {
            Generator next = next(read, sidebarTier, fourTeams, now, scheduled);
            usual = scheduled.every();
            return next;
        }

        private Generator next(Generator read, int sidebarTier, boolean fourTeams, long now, Scheduled scheduled) {
            String known = sidebarTier >= 1 && sidebarTier <= 3 ? TIERS[sidebarTier] : "";
            if (read.count() > 0 && read.seconds() >= 0) return seen(read, known, fourTeams, now);
            if (seconds < 0) { // never seen this game
                return scheduled.seconds() < 0 ? read : new Generator(read.count(), scheduled.seconds(), known, true);
            }
            if (!known.isEmpty() && !known.equals(tier)) {
                // The tier went up while you were away: the spawn on its way still comes, then the shorter wait.
                seconds = scheduled.seen() ? scheduled.seconds() : left(fourTeams, now);
                at = now;
                interval = 0;
                tier = known;
            }
            usual = scheduled.every();
            return new Generator(read.count(), left(fourTeams, now), tier, true);
        }

        private Generator seen(Generator read, String known, boolean fourTeams, long now) {
            if (seconds >= 0 && now - at < 5000 && read.seconds() > seconds + 2) learn(read.seconds(), fourTeams, now);
            String shown = read.tier().isEmpty() ? known : read.tier();
            if (!shown.isEmpty() && !shown.equals(tier)) {
                if (!tier.isEmpty()) interval = 0; // tier went up: relearn
                tier = shown;
            }
            seconds = read.seconds();
            at = now;
            return new Generator(read.count(), read.seconds(), shown, false);
        }

        // The timer wrapped: a spawn just happened.
        private void learn(int next, boolean fourTeams, long now) {
            // Count the seconds since the last reading too, in case the wrap happened out of range.
            interval = next + (int) ((now - at) / 1000) - seconds + 1;
            if (usual > 0 && Math.abs(usual - interval) <= 2) {
                interval = usual;
                return;
            }
            for (int t = 1; t <= 3; t++) {
                int every = Generators.interval(diamond, t, fourTeams);
                if (Math.abs(every - interval) <= 2) interval = every;
            }
        }

        private int left(boolean fourTeams, long now) {
            int every = interval > 0 ? interval : usual > 0 ? usual : Generators.interval(diamond, tier, fourTeams);
            long left = seconds - (now - at) / 1000;
            return (int) (left < 0 ? Math.floorMod(left, (long) every) : left);
        }
    }
}
