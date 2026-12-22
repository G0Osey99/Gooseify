package dev.gooseify.client.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerTest {
    @Test
    void knowsHypixelsAddresses() {
        for (String address : new String[]{"mc.hypixel.net", "hypixel.net", "MC.Hypixel.NET:25565", "alpha.hypixel.net", "mc.hypixel.net.", "ptr.hypixel.io"}) {
            assertTrue(Server.isHypixel(address), address);
        }
    }

    @Test
    void isNotFooledByLookalikes() {
        for (String address : new String[]{"nothypixel.net", "hypixel.net.example.com", "localhost", "", "hypixel.network"}) {
            assertFalse(Server.isHypixel(address), address);
        }
    }
}
