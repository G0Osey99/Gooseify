package dev.gooseify.client.video;

import java.util.concurrent.atomic.AtomicIntegerArray;

/** How far each row of a frame has got, for the threads that wait for one another. The last place counts whole rows, ready for later frames. */
final class Progress {
    private final AtomicIntegerArray done;
    private volatile int waiting;
    private volatile boolean stopped;

    Progress(int rows) {
        done = new AtomicIntegerArray(rows + 1);
    }

    void reset() {
        for (int i = 0; i < done.length(); i++) done.set(i, 0);
    }

    void reach(int row, int count) {
        done.set(row, count);
        if (waiting > 0) wake();
    }

    private synchronized void wake() {
        notifyAll();
    }

    void rows(int count) {
        reach(done.length() - 1, count);
    }

    void awaitRows(int count) {
        await(done.length() - 1, count);
    }

    /** Waits until the row has got that far, and returns how far it is. */
    int await(int row, int count) {
        for (int i = 0; i < 2000; i++) {
            int now = done.get(row);
            if (now >= count) return now;
            if (stopped) throw new Stopped();
            Thread.onSpinWait();
        }
        synchronized (this) {
            waiting++;
            try {
                while (done.get(row) < count) {
                    if (stopped) throw new Stopped();
                    wait(100);
                }
            } catch (InterruptedException e) {
                throw new Stopped();
            } finally {
                waiting--;
            }
        }
        return done.get(row);
    }

    /** Lets everyone go who waits here: the work is off. */
    void stop() {
        stopped = true;
        wake();
    }

    /** Thrown in threads whose work isn't wanted any more. */
    static final class Stopped extends RuntimeException {
        private static final long serialVersionUID = 1;

        Stopped() {
            super("stopped", null, false, false);
        }
    }
}
