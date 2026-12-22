package dev.gooseify.client.module.hud;

import static dev.gooseify.client.module.Modules.add;

/** The plain readouts. In the order the menu shows them. */
public final class HudMods {
    public static final Fps FPS = add(new Fps());
    public static final Cps CPS = add(new Cps());
    public static final Keystrokes KEYSTROKES = add(new Keystrokes());
    public static final Ping PING = add(new Ping());
    public static final Armour ARMOUR = add(new Armour());
    public static final Effects EFFECTS = add(new Effects());
    public static final Sidebar SCOREBOARD = add(new Sidebar());
    public static final BossBars BOSS_BAR = add(new BossBars());
    public static final Combo COMBO = add(new Combo());
    public static final Reach REACH = add(new Reach());
    public static final HeldCount HELD_COUNT = add(new HeldCount());
    public static final Coordinates COORDINATES = add(new Coordinates());
    public static final Direction DIRECTION = add(new Direction());
    public static final Speed SPEED = add(new Speed());
    public static final Clock CLOCK = add(new Clock());
    public static final SessionTime SESSION = add(new SessionTime());
    public static final ServerAddress SERVER = add(new ServerAddress());
    public static final MemoryUse MEMORY = add(new MemoryUse());
    public static final PackDisplay PACK = add(new PackDisplay());

    private HudMods() {
    }

    /** Loads this class, which registers the modules above. */
    public static void register() {
    }
}
