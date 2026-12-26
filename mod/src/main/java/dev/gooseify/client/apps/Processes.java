package dev.gooseify.client.apps;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.IntToLongFunction;

/**
 * Which processes to listen to for an app. Windows can only give the sound of a process together with all it has started, and that isn't always one
 * app: a link clicked in Discord can start the browser, and Explorer has started nearly everything, the game too.
 */
final class Processes {
    /** @param id its exe's file name in lower case, without .exe */
    record One(int parent, String id) {
    }

    private final Map<Integer, One> all;
    private final IntToLongFunction started;
    private final int self;

    /** @param started when a process began, in any unit, or 0 if that's a secret */
    Processes(Map<Integer, One> all, IntToLongFunction started, int self) {
        this.all = all;
        this.started = started;
        this.self = self;
    }

    /** Null if there's no such process. */
    String id(int pid) {
        One one = all.get(pid);
        return one == null ? null : one.id;
    }

    /** 0 if there's none any more. Windows gives a number again once its process has ended, so a parent that's younger isn't one. */
    private int parent(int pid) {
        One one = all.get(pid);
        if (one == null || one.parent == pid || !all.containsKey(one.parent)) return 0;
        long born = started.applyAsLong(pid), before = started.applyAsLong(one.parent);
        return born != 0 && before > born ? 0 : one.parent;
    }

    /** Whether it's the process or one that it started, or that one started, and so on. */
    private boolean within(int pid, int root) {
        // As many steps as there are processes, in case two claim to have started each other.
        for (int steps = all.size(); pid != 0 && steps >= 0; steps--) {
            if (pid == root) return true;
            pid = parent(pid);
        }
        return false;
    }

    /** Whether listening to it means hearing no other app, of those that have something to play sound with. */
    private boolean alone(int root, String id, Set<Integer> sounding) {
        if (within(self, root)) return false;
        for (int pid : sounding) if (!id.equals(id(pid)) && within(pid, root)) return false;
        return true;
    }

    /** Browsers and Discord play from one of their many processes, and change which. The first one has started them all. */
    private int first(int pid, String id, Set<Integer> sounding) {
        int root = pid;
        while (true) {
            int up = parent(root);
            // The last is for numbers given again, which can make two processes look like each other's parent.
            if (up == 0 || !id.equals(id(up)) || !alone(up, id, sounding) || within(up, pid)) return root;
            root = up;
        }
    }

    /**
     * The processes to listen to for an app, none of them within another. Empty if it isn't running, or can't be heard without hearing the game or
     * another app too: that one may be just what the player left out.
     *
     * @param now      those listened to until now. They stay if they can, as every change leaves a short gap
     * @param sounding all processes of any app that have something to play sound with
     */
    Set<Integer> of(String id, Set<Integer> now, Set<Integer> sounding) {
        Set<Integer> chosen = new LinkedHashSet<>();
        for (int pid : now) if (id.equals(id(pid)) && alone(pid, id, sounding)) chosen.add(pid);
        for (int pid : sounding) {
            if (!id.equals(id(pid)) || !alone(pid, id, sounding) || chosen.stream().anyMatch(root -> within(pid, root))) continue;
            chosen.add(first(pid, id, sounding));
        }
        chosen.removeIf(pid -> chosen.stream().anyMatch(root -> root != pid && within(pid, root)));
        return chosen;
    }
}
