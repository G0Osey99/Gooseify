package dev.gooseify.client.apps;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.util.UUID;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

/** One of Windows' COM objects. Its functions go by their place in its table, and closing it gives it back. */
final class Com implements AutoCloseable {
    /** The interfaces used here. Each has so many functions, counting the three that every one has, and nothing past them is ever called. */
    enum Kind {
        UNKNOWN("00000000-0000-0000-C000-000000000046", 3),
        AGILE("94EA2B94-E9CC-49E0-C0FF-EE64CA8F5B90", 3),
        DEVICES("A95664D2-9614-4F35-A746-DE8DB63617E6", 8),
        DEVICE_LIST("0BD7A1BE-7A1A-44DB-8397-CC5392387B5E", 5),
        DEVICE("D666063F-1587-4E43-81F1-B948E807363F", 7),
        SESSIONS("77AA99A0-1BD6-484F-8BC7-2C654C9A9B6F", 10),
        SESSION_LIST("E2F5BB11-0570-40CA-ACDD-3AA01277DEE8", 5),
        SESSION("BFB7FF88-7239-4FC9-8FA2-07C950BE9C6D", 17),
        CLIENT("1CB9AD4C-DBFA-4C32-B178-C2F568A703B2", 15),
        READER("C8ADBD64-E71E-48A0-A4DE-185C395CD317", 6),
        ACTIVATING("72A22D78-CDE4-431D-B8CC-843A71199B6D", 4),
        ACTIVATED("41D949AB-9862-444A-80F6-C261334DA5EB", 4);

        final MemorySegment id;
        final int functions;

        Kind(String id, int functions) {
            this.id = guid(Arena.global(), id);
            this.functions = functions;
        }
    }

    /** Windows said no. */
    static final class Refused extends IOException {
        final int result;

        Refused(String what, int result) {
            super("%s (Windows' error %08X)".formatted(what, result));
            this.result = result;
        }
    }

    private static final int QUERY = 0, RELEASE = 2;
    private static final MethodHandle PLAIN = shape(), P = shape(ADDRESS), PP = shape(ADDRESS, ADDRESS), I = shape(JAVA_INT), IP = shape(JAVA_INT, ADDRESS),
            IIP = shape(JAVA_INT, JAVA_INT, ADDRESS), PIPP = shape(ADDRESS, JAVA_INT, ADDRESS, ADDRESS), PPPPP = shape(ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS),
            IILLPP = shape(JAVA_INT, JAVA_INT, JAVA_LONG, JAVA_LONG, ADDRESS, ADDRESS);

    private final MemorySegment object, table;
    private final MemorySegment[] functions;

    /** Takes over what the pointer at {@code out} refers to. */
    Com(Kind kind, MemorySegment out) throws IOException {
        object = out.get(ADDRESS, 0);
        if (object.address() == 0) throw new IOException("Windows gave nothing back");
        table = object.reinterpret(ADDRESS.byteSize()).get(ADDRESS, 0).reinterpret(kind.functions * ADDRESS.byteSize());
        functions = new MemorySegment[kind.functions];
    }

    private static MethodHandle shape(MemoryLayout... arguments) {
        return Linker.nativeLinker().downcallHandle(FunctionDescriptor.of(JAVA_INT, ADDRESS).appendArgumentLayouts(arguments));
    }

    static MemorySegment guid(Arena arena, String text) {
        UUID id = UUID.fromString(text);
        long high = id.getMostSignificantBits();
        MemorySegment guid = arena.allocate(16, 8);
        guid.set(JAVA_INT, 0, (int) (high >>> 32));
        guid.set(JAVA_SHORT, 4, (short) (high >>> 16));
        guid.set(JAVA_SHORT, 6, (short) high);
        // The second half is in the order it's written.
        guid.set(JAVA_LONG, 8, Long.reverseBytes(id.getLeastSignificantBits()));
        return guid;
    }

    static int check(int result, String what) throws IOException {
        if (result < 0) throw new Refused(what, result);
        return result;
    }

    /** The same object, seen as something else it is. */
    Com as(Kind kind, String what) throws IOException {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ADDRESS);
            check(call(QUERY, kind.id, out), what);
            return new Com(kind, out);
        }
    }

    @Override
    public void close() {
        call(RELEASE);
    }

    private MemorySegment at(int function) {
        MemorySegment known = functions[function];
        return known != null ? known : (functions[function] = table.getAtIndex(ADDRESS, function));
    }

    int call(int function) {
        try {
            return (int) PLAIN.invokeExact(at(function), object);
        } catch (Throwable e) {
            throw unexpected(e);
        }
    }

    int call(int function, MemorySegment a) {
        try {
            return (int) P.invokeExact(at(function), object, a);
        } catch (Throwable e) {
            throw unexpected(e);
        }
    }

    int call(int function, MemorySegment a, MemorySegment b) {
        try {
            return (int) PP.invokeExact(at(function), object, a, b);
        } catch (Throwable e) {
            throw unexpected(e);
        }
    }

    int call(int function, int a) {
        try {
            return (int) I.invokeExact(at(function), object, a);
        } catch (Throwable e) {
            throw unexpected(e);
        }
    }

    int call(int function, int a, MemorySegment b) {
        try {
            return (int) IP.invokeExact(at(function), object, a, b);
        } catch (Throwable e) {
            throw unexpected(e);
        }
    }

    int call(int function, int a, int b, MemorySegment c) {
        try {
            return (int) IIP.invokeExact(at(function), object, a, b, c);
        } catch (Throwable e) {
            throw unexpected(e);
        }
    }

    int call(int function, MemorySegment a, int b, MemorySegment c, MemorySegment d) {
        try {
            return (int) PIPP.invokeExact(at(function), object, a, b, c, d);
        } catch (Throwable e) {
            throw unexpected(e);
        }
    }

    int call(int function, MemorySegment a, MemorySegment b, MemorySegment c, MemorySegment d, MemorySegment e) {
        try {
            return (int) PPPPP.invokeExact(at(function), object, a, b, c, d, e);
        } catch (Throwable t) {
            throw unexpected(t);
        }
    }

    int call(int function, int a, int b, long c, long d, MemorySegment e, MemorySegment f) {
        try {
            return (int) IILLPP.invokeExact(at(function), object, a, b, c, d, e, f);
        } catch (Throwable t) {
            throw unexpected(t);
        }
    }

    /** What calls Windows can only throw if it was called wrongly. */
    static RuntimeException unexpected(Throwable e) {
        if (e instanceof RuntimeException known) return known;
        if (e instanceof Error error) throw error;
        return new IllegalStateException(e);
    }
}
