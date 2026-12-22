package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Slider;

import java.time.LocalTime;

/** Changes the sky and daylight on this screen only. */
public final class TimeChanger extends Module {
    public enum Source {
        FIXED("Fixed"), CLOCK("Your clock"), SERVER("Server");

        private final String label;

        Source(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final Choice<Source> source = choice("source", "Time", Source.FIXED);
    private final Slider hour = slider("hour", "Time of day", 12, 0, 23, 1).unit(":00").when(() -> source.is(Source.FIXED));

    public TimeChanger() {
        super("time-changer", "Time changer", "Choose the time of day you see", Icons.CLOCK, Category.VISUAL, false);
        keywords("day night sun moon sky");
    }

    public long time(long server) {
        if (!active()) return server;
        return switch (source.get()) {
            case FIXED -> keepDay(server, ticks(hour.get()));
            case CLOCK -> keepDay(server, ticks(LocalTime.now().toSecondOfDay() / 3600.0));
            case SERVER -> server;
        };
    }

    /** Minecraft's day starts at six in the morning. */
    static long ticks(double hour) {
        return Math.floorMod(Math.round(hour * 1000) - 6000, 24000L);
    }

    private static long keepDay(long server, long timeOfDay) {
        return server - Math.floorMod(server, 24000L) + timeOfDay;
    }
}
