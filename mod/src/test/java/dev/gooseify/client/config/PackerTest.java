package dev.gooseify.client.config;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.DataFormatException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PackerTest {
    private final byte[] text = "{\"modules\":{\"fps\":{\"on\":true}}}".repeat(200).getBytes(StandardCharsets.UTF_8);

    @Test
    void roundTrip() throws Exception {
        byte[] packed = Packer.deflate(text);
        assertTrue(packed.length < text.length / 10);
        assertArrayEquals(text, Packer.inflate(packed, text.length));
    }

    @Test
    void refusesMoreThanTheLimit() {
        byte[] bomb = Packer.deflate(new byte[10_000_000]);
        assertThrows(DataFormatException.class, () -> Packer.inflate(bomb, 1 << 20));
    }

    @Test
    void refusesDamagedText() {
        byte[] packed = Packer.deflate(text);
        assertThrows(DataFormatException.class, () -> Packer.inflate(Arrays.copyOf(packed, packed.length / 2), 1 << 20));
        assertThrows(DataFormatException.class, () -> Packer.inflate(new byte[0], 1 << 20));
    }
}
