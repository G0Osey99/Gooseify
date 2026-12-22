package dev.gooseify.core;

import dev.gooseify.core.net.Http;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/** A made-up clock, network and settings. */
public final class TestKit {
    private TestKit() {}

    public static final class FakeClock implements Clock {
        // Monday 21 December 2026, 18:00 UTC.
        private long millis = 10_000_000, epoch = 1_797_876_000_000L;

        @Override public synchronized long millis() { return millis; }
        @Override public synchronized long epochMillis() { return epoch; }

        public synchronized void advance(long ms) {
            millis += ms;
            epoch += ms;
        }
    }

    public static final class FakeHttp implements Http {
        public final List<Request> requests = new ArrayList<>();
        public Function<Request, Response> answer = r -> Response.of(404, "");

        @Override
        public synchronized Response send(Request request) {
            requests.add(request);
            return answer.apply(request);
        }

        public synchronized long count(String part) {
            return requests.stream().filter(r -> r.url().contains(part)).count();
        }
    }

    /** Holds work until it's run, to see the order things are started in. */
    public static final class ManualExecutor implements Executor {
        public final ArrayDeque<Runnable> waiting = new ArrayDeque<>();

        @Override public void execute(Runnable command) { waiting.add(command); }

        public void runAll() {
            while (!waiting.isEmpty()) waiting.poll().run();
        }
    }

    public static final class FakeSettings implements Supplier<Settings> {
        private final AtomicReference<Settings> now = new AtomicReference<>(Settings.builder().hypixelKey("good").build());
        private Settings.Builder builder = Settings.builder().hypixelKey("good");

        @Override public Settings get() { return now.get(); }

        public void set(UnaryOperator<Settings.Builder> change) {
            builder = change.apply(builder);
            now.set(builder.build());
        }
    }

    /** Mojang gives every name the account "id-name", Hypixel 10 final kills; "good" is the key. */
    public static Http.Response api(Http.Request r) {
        String url = r.url(), who = url.substring(url.lastIndexOf('/') + 1);
        if (url.contains("mojang")) return Http.Response.of(200, "{\"id\":\"" + uuid(who) + "\"}");
        if (url.contains("api.hypixel.net/v2/player")) {
            if (!"good".equals(r.headers().get("API-Key"))) return Http.Response.of(403, "");
            return Http.Response.of(200, player(name(url.substring(url.lastIndexOf('=') + 1))));
        }
        return Http.Response.of(404, "");
    }

    /** A version-4 account UUID that spells the name, so a reply can find it again. */
    public static String uuid(String name) {
        StringBuilder hex = new StringBuilder();
        for (char c : name.toCharArray()) hex.append(String.format("%02x", (int) c));
        String s = (hex + "0".repeat(32)).substring(0, 12) + "4" + (hex + "0".repeat(32)).substring(12, 31);
        return s;
    }

    public static String name(String uuid) {
        String hex = uuid.substring(0, 12) + uuid.substring(13);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i + 1 < hex.length(); i += 2) {
            int c = Integer.parseInt(hex.substring(i, i + 2), 16);
            if (c != 0) out.append((char) c);
        }
        return out.toString();
    }

    public static String player(String name) {
        return "{\"player\":{\"displayname\":\"" + name + "\",\"stats\":{\"Bedwars\":{\"final_kills_bedwars\":10},"
                + "\"SkyWars\":{\"wins\":4},\"Duels\":{\"wins\":8}}}}";
    }
}
