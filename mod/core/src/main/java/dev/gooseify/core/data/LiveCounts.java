package dev.gooseify.core.data;

import java.util.Arrays;

/**
 * The session's live numbers: Hypixel's own, plus what chat has shown since Hypixel last saved a game. No clock, lock
 * or network of its own.
 */
public final class LiveCounts {
    public enum Event { FINAL, FINAL_DEATH, BED, BED_LOST }

    public record Counts(int finals, int finalDeaths, int beds, int bedsLost) {
        int[] array() { return new int[] {finals, finalDeaths, beds, bedsLost}; }
        static Counts of(int[] a) { return new Counts(a[0], a[1], a[2], a[3]); }
    }

    // Hypixel saves a game shortly after it ends. This long after, its numbers include it for certain, and anything
    // still ahead of them was miscounted or didn't count.
    private static final long SAVED_AFTER_SEC = 90;

    private int[] api = new int[4], start = new int[4];
    private final int[] live = new int[4];
    private boolean inGame;
    private long endedAt;      // when the last game ended, until Hypixel surely has it
    private long unsavedSince; // the same for the game before the one being played

    /** Whichever is ahead, so a count moves at once and isn't added twice. */
    public Counts now() {
        int[] out = new int[4];
        for (int i = 0; i < 4; ++i) out[i] = Math.max(api[i], start[i] + live[i]);
        return Counts.of(out);
    }

    public boolean inGame() { return inGame; }

    public void gameStarted(long now) {
        unsavedSince = inGame ? now : endedAt; // the game before this one, if Hypixel may not have it yet
        start = now().array();
        Arrays.fill(live, 0);
        endedAt = 0;
        inGame = true;
    }

    public void leftServer(long now) {
        if (inGame) endedAt = now;
        inGame = false;
    }

    /** The game being played won't be in Hypixel's numbers after all: as if it hadn't started. */
    public void doesNotCount() {
        if (!inGame) return;
        Arrays.fill(live, 0);
        inGame = false;
        endedAt = unsavedSince; // the one before still has to be saved
        unsavedSince = 0;
    }

    public void count(Event e) {
        if (inGame) ++live[e.ordinal()];
    }

    /** New numbers from Hypixel, asked for at askedAt. */
    public void fetched(Counts fresh, long askedAt) {
        api = fresh.array();
        if (!inGame && endedAt != 0 && askedAt - endedAt >= SAVED_AFTER_SEC) {
            start = fresh.array();
            Arrays.fill(live, 0);
            endedAt = unsavedSince = 0;
        } else if (inGame && unsavedSince != 0 && askedAt - unsavedSince >= SAVED_AFTER_SEC) {
            // Only this game is still open: take back what earlier ones were over by.
            for (int i = 0; i < 4; ++i) start[i] = Math.min(start[i], api[i]);
            unsavedSince = 0;
        }
    }
}
