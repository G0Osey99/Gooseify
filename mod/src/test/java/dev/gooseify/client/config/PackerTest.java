package dev.gooseify.client.config;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PackerTest {
    private final byte[] text = "{\"modules\":{\"fps\":{\"on\":true}}}".repeat(200).getBytes(StandardCharsets.UTF_8);

    private static byte[] deflate(byte[] raw) {
        try (Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION, true)) {
            deflater.setInput(raw);
            deflater.finish();
            byte[] packed = new byte[raw.length];
            return Arrays.copyOf(packed, deflater.deflate(packed));
        }
    }

    @Test
    void unpacks() throws Exception {
        assertArrayEquals(text, Packer.inflate(deflate(text), text.length));
    }

    @Test
    void refusesMoreThanTheLimit() {
        byte[] bomb = deflate(new byte[10_000_000]);
        assertThrows(DataFormatException.class, () -> Packer.inflate(bomb, 1 << 20));
    }

    @Test
    void refusesDamagedText() {
        byte[] packed = deflate(text);
        assertThrows(DataFormatException.class, () -> Packer.inflate(Arrays.copyOf(packed, packed.length / 2), 1 << 20));
        assertThrows(DataFormatException.class, () -> Packer.inflate(new byte[0], 1 << 20));
    }
}
