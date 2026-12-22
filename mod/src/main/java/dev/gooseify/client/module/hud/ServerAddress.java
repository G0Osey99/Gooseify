package dev.gooseify.client.module.hud;

import dev.gooseify.client.gfx.Icons;
import dev.gooseify.client.hud.TextHud;
import dev.gooseify.client.module.Category;
import dev.gooseify.client.util.Server;

public final class ServerAddress extends TextHud {
    private String address = "";

    public ServerAddress() {
        super("server", "Server address", "The server you're on", Icons.SERVER, Category.HUD, false, Spots.server(), Layout.VALUE_ONLY);
        keywords("ip hypixel name");
        styled();
    }

    @Override
    public void tick() {
        String joined = Server.address();
        address = joined == null ? "Single player" : joined;
    }

    @Override
    protected String value(boolean sample) {
        return sample ? "mc.hypixel.net" : address;
    }

    @Override
    protected String label() {
        return "Server";
    }
}
