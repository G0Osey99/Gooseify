package dev.gooseify.client.module.pvp;

import static dev.gooseify.client.module.Modules.add;

/** PvP, visual and utility modules. In the order the menu shows them. */
public final class PvpMods {
    public static final ToggleSprint TOGGLE_SPRINT = add(new ToggleSprint());
    public static final ToggleSneak TOGGLE_SNEAK = add(new ToggleSneak());
    public static final OldAnimations OLD_ANIMATIONS = add(new OldAnimations());
    public static final Crosshair CROSSHAIR = add(new Crosshair());
    public static final HitMarker HIT_MARKER = add(new HitMarker());
    public static final Hitboxes HITBOXES = add(new Hitboxes());
    public static final TntTimer TNT_TIMER = add(new TntTimer());
    public static final CustomSounds CUSTOM_SOUNDS = add(new CustomSounds());

    public static final Zoom ZOOM = add(new Zoom());
    public static final BlockOutline BLOCK_OUTLINE = add(new BlockOutline());
    public static final Fullbright FULLBRIGHT = add(new Fullbright());
    public static final TimeChanger TIME_CHANGER = add(new TimeChanger());
    public static final Weather WEATHER = add(new Weather());
    public static final Fov FOV = add(new Fov());
    public static final HeldItem HELD_ITEM = add(new HeldItem());
    public static final HurtCamera HURT_CAMERA = add(new HurtCamera());
    public static final ViewBobbing VIEW_BOBBING = add(new ViewBobbing());
    public static final Overlays OVERLAYS = add(new Overlays());
    public static final SkinLayers SKIN_LAYERS = add(new SkinLayers());
    public static final Nametags NAMETAGS = add(new Nametags());
    public static final PlayerList PLAYER_LIST = add(new PlayerList());
    public static final Titles TITLES = add(new Titles());
    public static final Particles PARTICLES = add(new Particles());
    public static final MotionBlur MOTION_BLUR = add(new MotionBlur());
    public static final Glint GLINT = add(new Glint());
    public static final HitColour HIT_COLOUR = add(new HitColour());
    public static final ItemDrops ITEM_DROPS = add(new ItemDrops());
    public static final Freelook FREELOOK = add(new Freelook());

    public static final Chat CHAT = add(new Chat());
    public static final Waypoints WAYPOINTS = add(new Waypoints());
    public static final ChatTabs CHAT_TABS = add(new ChatTabs());
    public static final AutoText AUTO_TEXT = add(new AutoText());
    public static final ChatFilter CHAT_FILTER = add(new ChatFilter());
    public static final Screenshots SCREENSHOTS = add(new Screenshots());
    public static final Tooltips TOOLTIPS = add(new Tooltips());
    public static final NickHider NICK_HIDER = add(new NickHider());
    public static final InterfaceTweaks INTERFACE = add(new InterfaceTweaks());
    public static final DiscordStatus DISCORD_STATUS = new DiscordStatus();
    static {
        if (!DiscordStatus.application().isEmpty()) add(DISCORD_STATUS);
    }
    public static final Performance PERFORMANCE = add(new Performance());

    private PvpMods() {
    }

    /** Loads this class, which registers the modules above. */
    public static void register() {
    }
}
