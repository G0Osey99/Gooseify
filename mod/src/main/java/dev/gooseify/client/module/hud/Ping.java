package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.gfx.Theme;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.setting.Toggle;
import dev.gooseify.client.util.Server;
import net.minecraft.client.options.ServerListEntry;

public final class Ping extends TextHud {
    private final Toggle remembered = toggle("remembered", "Show the last known ping", true)
            .about("Hypixel hides it during games. This keeps your last real one, dimmed");
    private final Toggle coloured = toggle("coloured", "Colour by ping", false).about("Green, amber from 100 ms, red from 200 ms");

    private final PingReading reading = new PingReading();
    private long connection;

    public Ping() {
        super("ping", "Ping", "Your delay to the server", Icons.WIFI, Category.HUD, true, Spots.ping());
        keywords("latency ms lag connection");
        styled();
    }

    @Override
    public void tick() {
        if (connection != Joined.at()) {
            connection = Joined.at();
            reading.clear();
        }
        if (mc.isIntegratedServerRunning() || mc.getNetworkHandler() == null) return;
        var entry = mc.getNetworkHandler().getOnlinePlayer(mc.player.getUuid());
        ServerListEntry server = mc.getCurrentServerEntry();
        reading.update(entry == null ? -1 : entry.getPing(), server == null ? -1 : server.ping, Server.onHypixel());
    }

    @Override
    protected String value(boolean sample) {
        if (sample) return "43";
        if (mc.isIntegratedServerRunning() || reading.figure() < 0 || !reading.live() && !remembered.on()) return null;
        return Integer.toString(reading.figure());
    }

    @Override
    protected String label() {
        return "ms";
    }

    @Override
    protected int valueColour() {
        boolean sample = reading.figure() < 0;
        if (!sample && !reading.live()) return style().label.argb();
        if (!coloured.on()) return super.valueColour();
        int ms = sample ? 43 : reading.figure();
        return ms < 100 ? Theme.GOOD : ms < 200 ? Theme.CAUTION : Theme.BAD;
    }
}
