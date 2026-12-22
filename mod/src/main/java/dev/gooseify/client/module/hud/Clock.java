package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.setting.Choice;
import dev.gooseify.client.setting.Toggle;

import java.time.LocalTime;
import java.time.chrono.IsoChronology;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.FormatStyle;
import java.util.Locale;

public final class Clock extends TextHud {
    public enum Hours {
        TWELVE("4:07 PM"), TWENTY_FOUR("16:07");

        private final String label;

        Hours(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final Choice<Hours> hours = choice("hours", "Hours", usual());
    private final Toggle seconds = toggle("seconds", "Seconds", false);
    private int shownFor = -1;
    private String text = "";

    public Clock() {
        super("clock", "Clock", "The time where you are", Icons.CLOCK, Category.HUD, false, Spots.clock(), Layout.VALUE_ONLY);
        keywords("time hour watch real");
        hours.onChange(() -> shownFor = -1);
        seconds.onChange(() -> shownFor = -1);
        styled();
    }

    /** Whichever the player's country uses. */
    private static Hours usual() {
        String pattern = DateTimeFormatterBuilder.getLocalizedDateTimePattern(null, FormatStyle.SHORT, IsoChronology.INSTANCE, Locale.getDefault());
        return pattern.contains("a") || pattern.contains("B") ? Hours.TWELVE : Hours.TWENTY_FOUR;
    }

    @Override
    protected String value(boolean sample) {
        LocalTime now = LocalTime.now();
        int second = now.toSecondOfDay();
        if (second != shownFor) {
            shownFor = second;
            text = Words.clock(now.getHour(), now.getMinute(), now.getSecond(), hours.is(Hours.TWELVE), seconds.on());
        }
        return text;
    }

    @Override
    protected String label() {
        return "Time";
    }
}
