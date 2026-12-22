package dev.gooseify.core;

import dev.gooseify.core.util.Text;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** The queue of effects. Safe from any thread; nothing here blocks on I/O. */
public final class Outbox {
    private static final String PREFIX = "\u00a76[Gooseify] \u00a7r";
    private static final int MOST_WAITING = 8;
    private static final long SEND_EVERY_MS = 1000, REPEAT_MS = 4000;

    private final Clock clock;
    private final Supplier<Settings> settings;
    private final List<Effect> ready = new ArrayList<>();
    private final ArrayDeque<String> sends = new ArrayDeque<>();
    private final Map<String, Long> shown = new HashMap<>();
    private long sentAt = Long.MIN_VALUE / 2;

    public Outbox(Clock clock, Supplier<Settings> settings) {
        this.clock = clock;
        this.settings = settings;
    }

    public synchronized void print(String message) {
        ready.add(new Effect.Print(PREFIX + message));
    }

    public synchronized void send(String text) {
        String message = Text.sendable(text);
        if (!message.isEmpty() && sends.size() < MOST_WAITING) sends.add(message);
    }

    public synchronized void notify(NoticeKind kind, String title, String body, int color) {
        Settings s = settings.get();
        if (!s.notifications() || !s.notices().contains(kind)) return;
        long now = clock.millis();
        shown.values().removeIf(at -> now - at >= REPEAT_MS);
        if (shown.putIfAbsent(title + '\n' + body, now) == null) ready.add(new Effect.Notify(kind, title, body, color));
    }

    public synchronized List<Effect> drain() {
        long now = clock.millis();
        if (!sends.isEmpty() && now - sentAt >= SEND_EVERY_MS) {
            ready.add(new Effect.Send(sends.poll()));
            sentAt = now;
        }
        if (ready.isEmpty()) return List.of();
        List<Effect> out = List.copyOf(ready);
        ready.clear();
        return out;
    }
}
