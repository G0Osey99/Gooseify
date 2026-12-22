package dev.gooseify.client.hypixel;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/** Windows' own encryption for one user's data: another account on the PC can't read it. */
final class Dpapi {
    private static final int NO_WINDOWS = 1;
    /** DATA_BLOB: a length, and after the padding a pointer. */
    private static final MemoryLayout BLOB = MemoryLayout.structLayout(JAVA_INT, MemoryLayout.paddingLayout(4), ADDRESS);
    private static final long POINTER = 8;

    private Dpapi() {
    }

    static boolean available() {
        return System.getProperty("os.name").startsWith("Windows");
    }

    static byte[] protect(byte[] data) throws Exception {
        return call("CryptProtectData", data);
    }

    static byte[] unprotect(byte[] data) throws Exception {
        return call("CryptUnprotectData", data);
    }

    // Both take the same shape: in, description, entropy, reserved, prompt, flags, out.
    private static byte[] call(String function, byte[] data) throws Exception {
        try (Arena arena = Arena.ofConfined()) {
            Linker linker = Linker.nativeLinker();
            // Looked up for good: a lookup that ends with the arena unloads the library, which other code may be using.
            MethodHandle crypt = linker.downcallHandle(SymbolLookup.libraryLookup("crypt32", Arena.global()).find(function).orElseThrow(),
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS, JAVA_INT, ADDRESS));
            MethodHandle free = linker.downcallHandle(SymbolLookup.libraryLookup("kernel32", Arena.global()).find("LocalFree").orElseThrow(),
                    FunctionDescriptor.of(ADDRESS, ADDRESS));
            MemorySegment in = arena.allocate(BLOB), out = arena.allocate(BLOB), none = MemorySegment.NULL;
            in.set(JAVA_INT, 0, data.length);
            in.set(ADDRESS, POINTER, arena.allocateFrom(JAVA_BYTE, data));
            int worked = (int) crypt.invokeExact(in, none, none, none, none, NO_WINDOWS, out);
            if (worked == 0) throw new IllegalStateException(function + " failed");
            MemorySegment result = out.get(ADDRESS, POINTER);
            byte[] bytes = result.reinterpret(out.get(JAVA_INT, 0)).toArray(JAVA_BYTE);
            MemorySegment ignored = (MemorySegment) free.invokeExact(result);
            return bytes;
        } catch (Exception | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException(e);
        }
    }
}
