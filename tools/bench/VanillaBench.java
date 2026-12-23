import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.concurrent.Callable;

/**
 * Measures Mojang's own 1.8.9 the way the harness measures Gooseify: load a saved world, turn at a steady speed, note
 * how long every frame took. The game's classes are untouched; only the jar's signature is left out, or Java would refuse
 * this class beside them. Its profiler object is swapped for one that also takes the
 * time, since the game calls that at the start of each frame. Names are the jar's own: ave is Minecraft, nt Profiler.
 *
 *   java … VanillaBench <world> <warm-up seconds> <seconds> <degrees a second> <the game's own arguments>
 *
 * With -Dpicture=<folder> and -Dyaw and -Dpitch it takes one picture after the warm-up instead.
 */
public final class VanillaBench {
    private static final String PICTURE = System.getProperty("picture");

    static final class Frames extends nt {
        private final long[] times = new long[2_000_000];
        private final float spin;
        private final long warm, length;
        private int count;
        private long started, last;
        private float from;

        Frames(float spin, long warm, long length) {
            this.spin = spin;
            this.warm = warm;
            this.length = length;
        }

        @Override
        public void a(String section) {
            if (section.equals("root")) frame();
            super.a(section);
        }

        private void frame() {
            ave game = ave.A();
            if (game.h == null || game.m != null) return;
            long now = System.nanoTime();
            if (started == 0) {
                started = now;
                from = game.h.y;
            }
            if (PICTURE != null) {
                game.h.y = game.h.A = Float.parseFloat(System.getProperty("yaw"));
                game.h.z = game.h.B = Float.parseFloat(System.getProperty("pitch"));
                if (now - started > warm) {
                    avj.a(new java.io.File(PICTURE), "vanilla.png", game.d, game.e, game.b());
                    Runtime.getRuntime().halt(0);
                }
                return;
            }
            game.h.y = game.h.A = from + (now - started) / 1e9f * spin;
            if (now - started > warm && last != 0 && count < times.length) times[count++] = now - last;
            last = now;
            if (now - started > warm + length) {
                long[] sorted = Arrays.copyOf(times, count);
                Arrays.sort(sorted);
                double total = 0, slow = 0;
                for (long t : sorted) total += t;
                int tail = Math.max(1, count / 100);
                for (int i = count - tail; i < count; i++) slow += sorted[i];
                System.out.printf("[bench] FPS avg=%.0f low1=%.0f p50=%.2fms p99=%.2fms max=%.2fms frames=%d%n", count * 1e9 / total,
                        tail * 1e9 / slow, sorted[count / 2] / 1e6, sorted[(int) (count * 0.99)] / 1e6, sorted[count - 1] / 1e6, count);
                System.out.flush();
                Runtime.getRuntime().halt(0);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        String world = args[0];
        Frames frames = new Frames(Float.parseFloat(args[3]), Long.parseLong(args[1]) * 1_000_000_000L, Long.parseLong(args[2]) * 1_000_000_000L);
        Thread watcher = new Thread(() -> {
            try {
                while (ave.A() == null || ave.A().m == null) Thread.sleep(200);
                Thread.sleep(2000);
                ave game = ave.A();
                Field profiler = ave.class.getDeclaredField("A");
                profiler.setAccessible(true);
                profiler.set(game, frames);
                game.a((Callable<Object>) () -> {
                    game.a(world, world, null);
                    return null;
                });
                // Loading leaves a screen open for a moment, and an unwatched window opens the pause menu.
                game.t.z = false;
            } catch (Exception e) {
                e.printStackTrace();
                Runtime.getRuntime().halt(1);
            }
        });
        watcher.setDaemon(true);
        watcher.start();
        net.minecraft.client.main.Main.main(Arrays.copyOfRange(args, 4, args.length));
    }
}
