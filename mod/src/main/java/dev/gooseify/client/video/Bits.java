package dev.gooseify.client.video;

import java.util.Arrays;

/** Writes bits, highest first, into an array that grows. */
final class Bits {
    byte[] bytes;
    int size;
    private long hold;
    private int held;

    Bits(int room) {
        bytes = new byte[room];
    }

    void reset() {
        size = 0;
        hold = 0;
        held = 0;
    }

    /** The low {@code count} bits of the value, 32 at most. */
    void put(int count, long value) {
        hold = hold << count | value & (1L << count) - 1;
        held += count;
        while (held >= 8) {
            held -= 8;
            octet((int) (hold >>> held));
        }
    }

    void octet(int value) {
        if (size == bytes.length) bytes = Arrays.copyOf(bytes, size * 2);
        bytes[size++] = (byte) value;
    }

    /** Exp-Golomb, unsigned: ue(v). */
    void ue(int value) {
        int length = 32 - Integer.numberOfLeadingZeros(value + 1);
        put(length - 1, 0);
        put(length, value + 1);
    }

    /** Exp-Golomb, signed: se(v). */
    void se(int value) {
        ue(value > 0 ? 2 * value - 1 : -2 * value);
    }

    /** Fills up the last byte. */
    void align(int bit) {
        while (held != 0) put(1, bit);
    }

    byte[] toBytes() {
        return Arrays.copyOf(bytes, size);
    }
}
