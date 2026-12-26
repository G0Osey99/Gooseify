package dev.gooseify.client.apps;

import org.junit.jupiter.api.Test;

import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemoryLayout.PathElement;
import java.lang.foreign.MemorySegment;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HexFormat;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** What is handed to Windows, against how its headers declare it. */
class LayoutsTest {
    private static String hex(MemorySegment segment) {
        return HexFormat.of().formatHex(segment.toArray(JAVA_BYTE));
    }

    private static long at(MemoryLayout struct, String name) {
        return struct.byteOffset(PathElement.groupElement(name));
    }

    @Test
    void ids() {
        // As mmdeviceapi.h and ksmedia.h have them, byte by byte.
        assertEquals("3f0666d6" + "8715" + "434e" + "81f1b948e807363f", hex(Com.Kind.DEVICE.id));
        assertEquals("0000000000000000c000000000000046", hex(Com.Kind.UNKNOWN.id));
        try (Arena arena = Arena.ofConfined()) {
            assertEquals("0300000000001000800000aa00389b71", hex(Com.guid(arena, "00000003-0000-0010-8000-00AA00389B71")));
        }
    }

    @Test
    void processEntry() {
        MemoryLayout entry = MemoryLayout.structLayout(JAVA_INT.withName("size"), JAVA_INT, JAVA_INT.withName("pid"), MemoryLayout.paddingLayout(4), JAVA_LONG, JAVA_INT, JAVA_INT,
                JAVA_INT.withName("parent"), JAVA_INT, JAVA_INT, MemoryLayout.sequenceLayout(260, JAVA_SHORT).withName("exe"), MemoryLayout.paddingLayout(4));
        assertEquals(entry.byteSize(), Windows.ENTRY);
        assertEquals(at(entry, "pid"), Windows.ENTRY_PID);
        assertEquals(at(entry, "parent"), Windows.ENTRY_PARENT);
        assertEquals(at(entry, "exe"), Windows.ENTRY_EXE);
    }

    @Test
    void activation() {
        MemoryLayout params = MemoryLayout.structLayout(JAVA_INT, JAVA_INT.withName("process"), JAVA_INT);
        assertEquals(params.byteSize(), Activation.PARAMS);
        assertEquals(at(params, "process"), Activation.PARAMS_PROCESS);
        MemoryLayout variant = MemoryLayout.structLayout(JAVA_SHORT, JAVA_SHORT, JAVA_SHORT, JAVA_SHORT, JAVA_INT.withName("length"), MemoryLayout.paddingLayout(4), ADDRESS.withName("data"));
        assertEquals(variant.byteSize(), Activation.VARIANT);
        assertEquals(at(variant, "length"), Activation.VARIANT_LENGTH);
        assertEquals(at(variant, "data"), Activation.VARIANT_DATA);
    }

    @Test
    void format() {
        try (Arena arena = Arena.ofConfined()) {
            ByteBuffer format = Stream.format(arena).asByteBuffer().order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(40, format.remaining());
            assertEquals((short) 0xFFFE, format.getShort());
            assertEquals(2, format.getShort());
            assertEquals(48_000, format.getInt());
            assertEquals(48_000 * 8, format.getInt());
            assertEquals(8, format.getShort());
            assertEquals(32, format.getShort());
            assertEquals(22, format.getShort());
            assertEquals(32, format.getShort());
            assertEquals(3, format.getInt());
            assertEquals(3, format.getInt());
        }
    }

    @Test
    void counterRunsForDays() {
        assertEquals(1_000_000_000, Clock.nanos(10_000_000, 10_000_000));
        assertEquals(3L * 365 * 24 * 60 * 60 * 1_000_000_000 + 100, Clock.nanos(3L * 365 * 24 * 60 * 60 * 10_000_000 + 1, 10_000_000));
        // Older computers count at about 3 MHz.
        assertEquals(999_999_999, Clock.nanos(3_579_544, 3_579_545), 300);
    }
}
