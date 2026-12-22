package dev.gooseify.core.stats;

import dev.gooseify.core.util.Text;
import java.util.Collections;
import java.util.List;

/** Bed Wars' modes, levels and colours. */
public final class Bedwars {
    /** 0 is all of them together. Dreams count towards none. */
    public static final int MODES = 6;
    private static final String[] NAMES = {"Overall", "Solo", "Doubles", "3v3v3v3", "4v4v4v4", "4v4"};
    static final String[] KEYS = {"", "eight_one", "eight_two", "four_three", "four_four", "two_four"};
    static final List<BedwarsRecord> NO_MODES = Collections.nCopies(MODES, BedwarsRecord.NONE);

    // Colour codes per prestige (every 100 levels): the bracket, four digits, the star, the bracket.
    private static final String[] PRESTIGES = ("7777777 fffffff 6666666 bbbbbbb 2222222 3333333 4444444 ddddddd 9999999 5555555 "
            + "c6eabd5 7ffff77 7eeee67 7bbbb37 7aaaa27 7333397 7cccc47 7dddd57 7999917 7555587 "
            + "87ff778 ffee666 66ffb33 55dd6ee bbff778 ffaa222 44ccdd5 eeff888 aa2266e bb33991 "
            + "ee66cc4 993366e c4774cc 999dcc4 2add552 cc442aa aaab991 44ccb33 11955d1 ccaa399 "
            + "55cc66e ee6cdd5 193bf77 0588550 22ae65d ffbb333 3bee6d5 f4cc919 55c6eb3 2affaa2 "
            + "4459910 4cc6ef4 193bfe1 5defed5 3a282a3 2aefbd5 4cefec4 4623958 5c6fb39 7087ff7 "
            + "cffffcf 6efffb3 efe66fe aeeeeaa bbcccaa 33aafa3 9ddddb9 5ddddf5 066eeff aaaa228 "
            + "3bbbbf3 4c6ec6e 2af2af8 233bba2 88888d8 6622fff fff77c8 dcccc6d 87fffe8 6f262f6 "
            + "2aaac42 87fb391 fffffaf 8844cc8 fdddaaf 36666e3 dffffed 8666668 444ccff 9bbb339 "
            + "ddddd58 0c66cc4 2dddda2 f8888ff e648888 008877f eee00e0 dddeebe 0888880 87fffef "
            + "9bfffc4").split(" ");

    private Bedwars() {}

    public static String modeName(int mode) {
        return NAMES[mode > 0 && mode < MODES ? mode : 0];
    }

    /** The mode a lobby's "Mode: Doubles" line or /locraw's "BEDWARS_EIGHT_TWO" names. 0: a Dream, or it doesn't say. */
    public static int modeFrom(String text) {
        String s = Text.lower(text).stripTrailing();
        if (s.startsWith("bedwars_")) s = s.substring(8);
        if (s.equals("threes")) return 3;
        if (s.equals("fours")) return 4;
        for (int i = 1; i < MODES; ++i) {
            // The whole of it: "Rush Doubles" is a Dream.
            if (s.equals(Text.lower(NAMES[i])) || s.equals(KEYS[i])) return i;
        }
        return 0;
    }

    /** How many teams play a mode, by its number here. */
    public static int teams(int mode) { return mode <= 2 ? 8 : mode <= 4 ? 4 : 2; }

    /** The level from Hypixel's Experience value. */
    public static double star(long xp) {
        // Each prestige is 100 levels and 487,000 XP. Levels 1-4 of a prestige cost 500/1000/2000/3500, the rest 5000.
        double level = 100.0 * (xp / 487_000);
        long rest = xp % 487_000;
        for (long cost : new long[] {500, 1000, 2000, 3500}) {
            if (rest < cost) return level + (double) rest / cost;
            rest -= cost;
            level += 1;
        }
        return level + rest / 5000.0;
    }

    /** The level as Hypixel shows it by default, in its prestige's colours. */
    public static String levelText(int value) {
        int level = Math.max(value, 0);
        String colors = PRESTIGES[Math.min(level / 100, PRESTIGES.length - 1)];
        String digits = Integer.toString(level);
        char star = level < 1100 ? '\u272b' : level < 2100 ? '\u272a' : level < 3100 ? '\u269d' : '\u2725';
        var out = new Painted();
        out.add(colors.charAt(0), '[');
        for (int i = 0; i < digits.length(); ++i) out.add(colors.charAt(Math.min(i + 1, 4)), digits.charAt(i));
        out.add(colors.charAt(5), star);
        out.add(colors.charAt(6), ']');
        return out.toString();
    }

    // A colour code only where the colour changes.
    private static final class Painted {
        private final StringBuilder out = new StringBuilder();
        private char current;

        void add(char color, char c) {
            if (color != current) out.append(Text.SIGN).append(color);
            current = color;
            out.append(c);
        }

        @Override
        public String toString() { return out.toString(); }
    }
}
