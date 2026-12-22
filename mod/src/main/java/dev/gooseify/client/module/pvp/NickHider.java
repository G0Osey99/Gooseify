package dev.gooseify.client.module.pvp;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.module.Module;
import dev.gooseify.client.setting.Text;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.Names;
import net.minecraft.client.network.PlayerInfo;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Other names and skins on this screen, for recording. Nobody else sees a difference. */
public final class NickHider extends Module {
    private static final int EVERY_TICKS = 10;

    private final Toggle own = toggle("own", "Hide your name", true).group("Names");
    private final Text ownAs = text("own-as", "Show yours as", "You", 16).group("Names").when(own::on);
    private final Toggle others = toggle("others", "Hide everyone else's", false).group("Names").about("Player 1, Player 2 and so on, for everyone in the player list");
    private final Toggle ownSkin = toggle("own-skin", "Hide your skin", false).group("Skins");
    private final Toggle otherSkins = toggle("other-skins", "Hide everyone else's", false).group("Skins");

    /** Numbers stay with a name until the game closes, so a video can be followed. */
    private final Map<String, String> numbered = new LinkedHashMap<>();
    private int ticks;

    public NickHider() {
        super("nick-hider", "Nick hider", "Other names and skins, for videos", Icons.EYE_OFF, Category.UTILITY, false);
        keywords("name skin streamer record youtube privacy anonymous");
    }

    @Override
    public void tick() {
        if (ticks++ % EVERY_TICKS == 0) refresh();
    }

    /** Also asked for by the title screen, where nothing ticks. */
    public void refresh() {
        if (!active()) return;
        Map<String, String> names = new HashMap<>();
        String self = mc.getSession().getUsername();
        if (others.on()) {
            if (mc.getNetworkHandler() != null) for (PlayerInfo info : mc.getNetworkHandler().getOnlinePlayers()) {
                String name = info.getProfile().getName();
                if (name == null || name.equals(self) || !Names.canReplace(name)) continue;
                numbered.computeIfAbsent(name, n -> "Player " + (numbered.size() + 1));
            }
            names.putAll(numbered);
        }
        if (own.on()) names.put(self, ownAs.get().isBlank() ? "You" : ownAs.get());
        Names.replace(names);
    }

    @Override
    protected void onEnable() {
        ticks = 0;
    }

    @Override
    protected void onDisable() {
        Names.replace(Map.of());
    }

    public boolean hidesSkin(UUID player) {
        if (!active()) return false;
        boolean mine = player != null && player.equals(mc.getSession().getProfile().getId());
        return mine ? ownSkin.on() : otherSkins.on();
    }
}
