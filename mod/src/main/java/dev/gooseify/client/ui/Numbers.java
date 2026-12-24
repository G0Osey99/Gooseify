package dev.gooseify.client.ui;

import java.util.function.IntToDoubleFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Numbers in what sliders say and in what's typed into them. */
final class Numbers {
    private static final Pattern NUMBER = Pattern.compile("[-+]?\\d*[.,]?\\d+");

    private Numbers() {
    }

    /** The first one in this: 144 for "144 FPS", 1500 for "1,500" and 0.5 for "0,5x". Not a number if there's none. */
    static double in(String text) {
        Matcher found = NUMBER.matcher(text.replaceAll("(?<=[1-9]),(?=\\d{3}(\\D|$))", ""));
        return found.find() ? Double.parseDouble(found.group().replace(',', '.')) : Double.NaN;
    }

    /** As someone would type it. */
    static String plain(double number) {
        return number == Math.rint(number) ? String.valueOf((long) number) : String.valueOf(Math.round(number * 100) / 100.0);
    }

    /** The one of {@code count} values whose number is nearest to this. Below 0 if they have none. */
    static int nearest(double wanted, int count, IntToDoubleFunction numbers) {
        int best = -1;
        double off = Double.POSITIVE_INFINITY;
        for (int i = 0; i < count; i++) {
            double away = Math.abs(at(i, count, numbers) - wanted);
            if (away < off) {
                off = away;
                best = i;
            }
        }
        return best;
    }

    /** The number of one value. The first and the last can have a word instead, like Off or Unlimited: then it's the number that would follow. */
    static double at(int i, int count, IntToDoubleFunction numbers) {
        double number = numbers.applyAsDouble(i);
        int in = i == 0 ? 1 : i == count - 1 ? -1 : 0;
        if (!Double.isNaN(number) || in == 0 || count < 3) return number;
        return 2 * numbers.applyAsDouble(i + in) - numbers.applyAsDouble(i + 2 * in);
    }
}
