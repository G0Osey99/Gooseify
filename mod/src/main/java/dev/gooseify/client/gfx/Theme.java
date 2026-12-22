package dev.gooseify.client.gfx;

/** Every colour the client uses, as 0xAARRGGBB. docs/DESIGN.md explains the choices. */
public final class Theme {
    public static final int SIDEBAR = 0xFF0F0F10;
    public static final int WINDOW = 0xFF141415;
    public static final int CARD = 0xFF19191B;
    public static final int RAISED = 0xFF232325;
    public static final int RAISED_HOVER = 0xFF2C2C2F;
    public static final int HUD_PANEL = 0xF0141415;
    public static final int HAIRLINE = 0x14EDEDED;
    public static final int HAIRLINE_STRONG = 0x29EDEDED;
    public static final int ROW_STRIPE = 0x09EDEDED;
    public static final int SCRIM = 0x99000000;

    public static final int TEXT = 0xFFEDEDED;
    public static final int BRIGHT = 0xFFFFFFFF;
    public static final int SOFT = 0xFFA1A1A6;
    public static final int MUTED = 0xFF909096;
    public static final int DISABLED = 0xFF66666A;

    public static final int ON_ACCENT = 0xFF0A121F;
    public static final int GOOD = 0xFF4CC38A;
    public static final int BAD = 0xFFF0625F;
    public static final int CAUTION = 0xFFF5A524;
    public static final int PARTY = 0xFFF5CC5C;

    public static final int DEFAULT_ACCENT = 0xFF6CB4FF;
    private static int accent = DEFAULT_ACCENT;

    /** The threat ramp for FKDR and the like, lowest first. */
    public static final int[] THREAT = {0xFF8C8C91, 0xFFEDEDED, 0xFFF2D14A, 0xFFF5943B, 0xFFF0544F};

    /** Minecraft's text colours, section-sign codes 0 to f, the dark ones lightened so they read on a panel. */
    private static final int[] MC = {
            0xFF7A7A80, 0xFF6F8CFF, 0xFF3FC463, 0xFF35BDBD, 0xFFE8605C, 0xFFD070D8, 0xFFFFAA00, 0xFFB4B4B8,
            0xFF909096, 0xFF7F9BFF, 0xFF55FF55, 0xFF55FFFF, 0xFFFF6B6B, 0xFFFF7BFF, 0xFFFFFF55, 0xFFFFFFFF};

    private Theme() {
    }

    public static int accent() {
        return accent;
    }

    public static void setAccent(int argb) {
        accent = argb | 0xFF000000;
    }

    public static int mc(int code) {
        return MC[code & 15];
    }

    public static int alpha(int argb, float alpha) {
        int a = Math.round((argb >>> 24) * Math.clamp(alpha, 0f, 1f));
        return a << 24 | argb & 0xFFFFFF;
    }

    public static int mix(int from, int to, float t) {
        if (t <= 0) return from;
        if (t >= 1) return to;
        int a = Math.round((from >>> 24) + ((to >>> 24) - (from >>> 24)) * t);
        int r = Math.round((from >> 16 & 255) + ((to >> 16 & 255) - (from >> 16 & 255)) * t);
        int g = Math.round((from >> 8 & 255) + ((to >> 8 & 255) - (from >> 8 & 255)) * t);
        int b = Math.round((from & 255) + ((to & 255) - (from & 255)) * t);
        return a << 24 | r << 16 | g << 8 | b;
    }
}
