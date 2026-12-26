package dev.gooseify.client.apps;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

/** The plain functions of Windows that are needed. */
final class Windows {
    /** PROCESSENTRY32W: its size, and where in it the process, its parent and the exe's name are. */
    static final int ENTRY = 568, ENTRY_PID = 8, ENTRY_PARENT = 32, ENTRY_EXE = 44;
    /** OSVERSIONINFOW, and the build in it. */
    private static final int VERSION = 276, VERSION_BUILD = 12;
    private static final int LONGEST_PATH = 32_768;
    private static final int ANY_THREAD = 0, ANY_PLACE = 23, ALL_PROCESSES = 2, ASK_A_LITTLE = 0x1000, TOO_LATE = 258;
    /** The class behind IMMDeviceEnumerator. */
    private static final MemorySegment DEVICES = Com.guid(Arena.global(), "BCDE0395-E52F-467C-8E3D-C4579291692E");

    private static final MethodHandle COUNTER = function("kernel32", "QueryPerformanceCounter", JAVA_INT, ADDRESS);
    private static final MethodHandle FREQUENCY = function("kernel32", "QueryPerformanceFrequency", JAVA_INT, ADDRESS);
    private static final MethodHandle CLOSE = function("kernel32", "CloseHandle", JAVA_INT, ADDRESS);
    private static final MethodHandle EVENT = function("kernel32", "CreateEventW", ADDRESS, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS);
    private static final MethodHandle SIGNAL = function("kernel32", "SetEvent", JAVA_INT, ADDRESS);
    private static final MethodHandle WAIT = function("kernel32", "WaitForSingleObject", JAVA_INT, ADDRESS, JAVA_INT);
    private static final MethodHandle HURRY = function("avrt", "AvSetMmThreadCharacteristicsW", ADDRESS, ADDRESS, ADDRESS);
    private static final MethodHandle CALM = function("avrt", "AvRevertMmThreadCharacteristics", JAVA_INT, ADDRESS);
    private static final MethodHandle SNAPSHOT = function("kernel32", "CreateToolhelp32Snapshot", ADDRESS, JAVA_INT, JAVA_INT);
    private static final MethodHandle FIRST = function("kernel32", "Process32FirstW", JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle NEXT = function("kernel32", "Process32NextW", JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle OPEN = function("kernel32", "OpenProcess", ADDRESS, JAVA_INT, JAVA_INT, JAVA_INT);
    private static final MethodHandle TIMES = function("kernel32", "GetProcessTimes", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS);
    private static final MethodHandle PATH = function("kernel32", "QueryFullProcessImageNameW", JAVA_INT, ADDRESS, JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle ABOUT_SIZE = function("version", "GetFileVersionInfoSizeW", JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle ABOUT = function("version", "GetFileVersionInfoW", JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT, ADDRESS);
    private static final MethodHandle ABOUT_VALUE = function("version", "VerQueryValueW", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS);
    private static final MethodHandle OS_VERSION = function("ntdll", "RtlGetVersion", JAVA_INT, ADDRESS);
    private static final MethodHandle ENTER = function("ole32", "CoInitializeEx", JAVA_INT, ADDRESS, JAVA_INT);
    private static final MethodHandle CREATE = function("ole32", "CoCreateInstance", JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS, ADDRESS);
    private static final MethodHandle LEAVE = Linker.nativeLinker().downcallHandle(find("ole32", "CoUninitialize"), FunctionDescriptor.ofVoid());

    private Windows() {
    }

    private static MemorySegment find(String library, String name) {
        // Looked up for good: a lookup that ends with its arena unloads the library, which other code may be using.
        return SymbolLookup.libraryLookup(library, Arena.global()).findOrThrow(name);
    }

    static MethodHandle function(String library, String name, MemoryLayout result, MemoryLayout... arguments) {
        return Linker.nativeLinker().downcallHandle(find(library, name), FunctionDescriptor.of(result, arguments));
    }

    static MemorySegment text(Arena arena, String text) {
        return arena.allocateFrom(text, StandardCharsets.UTF_16LE);
    }

    static int build() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment version = arena.allocate(VERSION, 8);
            version.set(JAVA_INT, 0, VERSION);
            int result = (int) OS_VERSION.invokeExact(version);
            return result < 0 ? 0 : version.get(JAVA_INT, VERSION_BUILD);
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    static long counter() {
        return read(COUNTER);
    }

    static long frequency() {
        return read(FREQUENCY);
    }

    private static long read(MethodHandle what) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            int ignored = (int) what.invokeExact(out);
            return out.get(JAVA_LONG, 0);
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    /** Lets this thread use COM. Below 0 if it can't; otherwise it has to leave again before it ends. */
    static int enter() {
        try {
            return (int) ENTER.invokeExact(MemorySegment.NULL, ANY_THREAD);
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    static void leave() {
        try {
            LEAVE.invokeExact();
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    /** What knows all speakers and microphones. */
    static int devices(MemorySegment out) {
        try {
            return (int) CREATE.invokeExact(DEVICES, MemorySegment.NULL, ANY_PLACE, Com.Kind.DEVICES.id, out);
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    /** Something to wait for until it's signalled, once each time. NULL if there can't be one more. */
    static MemorySegment event() {
        try {
            return (MemorySegment) EVENT.invokeExact(MemorySegment.NULL, 0, 0, MemorySegment.NULL);
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    static void signal(MemorySegment event) {
        try {
            int ignored = (int) SIGNAL.invokeExact(event);
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    static void await(MemorySegment event, int ms) {
        try {
            int waited = (int) WAIT.invokeExact(event, ms);
            // It can't fail, but if it does, this shouldn't take a whole processor.
            if (waited != 0 && waited != TOO_LATE) Thread.sleep(10);
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    /** Puts this thread before all that isn't about sound, as every music player does. NULL if Windows won't; otherwise it has to calm down again. */
    static MemorySegment hurry() {
        try (Arena arena = Arena.ofConfined()) {
            // The number has to be 0 at first.
            return (MemorySegment) HURRY.invokeExact(text(arena, "Audio"), arena.allocate(JAVA_INT));
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    static void calm(MemorySegment hurry) {
        try {
            int ignored = (int) CALM.invokeExact(hurry);
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    static void close(MemorySegment handle) {
        try {
            int ignored = (int) CLOSE.invokeExact(handle);
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    static Processes processes() {
        Map<Integer, Processes.One> all = new HashMap<>();
        Map<Integer, Long> started = new HashMap<>();
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment snapshot = (MemorySegment) SNAPSHOT.invokeExact(ALL_PROCESSES, 0);
            if (snapshot.address() != -1) {
                try {
                    MemorySegment entry = arena.allocate(ENTRY, 8);
                    entry.set(JAVA_INT, 0, ENTRY);
                    int more = (int) FIRST.invokeExact(snapshot, entry);
                    while (more != 0) {
                        String exe = entry.asSlice(ENTRY_EXE).getString(0, StandardCharsets.UTF_16LE);
                        all.put(entry.get(JAVA_INT, ENTRY_PID), new Processes.One(entry.get(JAVA_INT, ENTRY_PARENT), AppName.id(exe)));
                        more = (int) NEXT.invokeExact(snapshot, entry);
                    }
                } finally {
                    close(snapshot);
                }
            }
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
        return new Processes(all, pid -> started.computeIfAbsent(pid, Windows::started), (int) ProcessHandle.current().pid());
    }

    private static MemorySegment open(int pid) throws Throwable {
        return (MemorySegment) OPEN.invokeExact(ASK_A_LITTLE, 0, pid);
    }

    /** In steps of 100 ns. 0 if this user may not know. */
    private static long started(int pid) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment process = open(pid);
            if (process.address() == 0) return 0;
            try {
                MemorySegment start = arena.allocate(JAVA_LONG), rest = arena.allocate(JAVA_LONG, 3);
                int known = (int) TIMES.invokeExact(process, start, rest, rest.asSlice(8), rest.asSlice(16));
                return known == 0 ? 0 : start.get(JAVA_LONG, 0);
            } finally {
                close(process);
            }
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    /** Where a process's exe is, or null if this user may not know. */
    static String exe(int pid) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment process = open(pid);
            if (process.address() == 0) return null;
            try {
                MemorySegment path = arena.allocate(LONGEST_PATH * 2, 2), length = arena.allocateFrom(JAVA_INT, LONGEST_PATH);
                int known = (int) PATH.invokeExact(process, 0, path, length);
                return known == 0 || length.get(JAVA_INT, 0) == 0 ? null : path.getString(0, StandardCharsets.UTF_16LE);
            } finally {
                close(process);
            }
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    /** What an exe says it is, in the first language it says it in, or null. */
    static String description(String exe) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment file = text(arena, exe);
            int size = (int) ABOUT_SIZE.invokeExact(file, MemorySegment.NULL);
            if (size <= 0) return null;
            MemorySegment about = arena.allocate(size, 8);
            int known = (int) ABOUT.invokeExact(file, 0, size, about);
            if (known == 0) return null;
            MemorySegment languages = about(arena, about, "\\VarFileInfo\\Translation", 1);
            if (languages == null || languages.byteSize() < 4) return null;
            int language = languages.get(JAVA_SHORT, 0) & 0xffff, letters = languages.get(JAVA_SHORT, 2) & 0xffff;
            MemorySegment said = about(arena, about, "\\StringFileInfo\\%04x%04x\\FileDescription".formatted(language, letters), 2);
            return said == null ? null : new String(said.toArray(JAVA_BYTE), StandardCharsets.UTF_16LE).split("\0", 2)[0];
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    /** @param unit how many bytes one of the length Windows gives is: it counts letters for texts */
    private static MemorySegment about(Arena arena, MemorySegment about, String what, int unit) throws Throwable {
        MemorySegment found = arena.allocate(ADDRESS), length = arena.allocate(JAVA_INT);
        int known = (int) ABOUT_VALUE.invokeExact(about, text(arena, what), found, length);
        long at = found.get(ADDRESS, 0).address() - about.address(), bytes = (long) length.get(JAVA_INT, 0) * unit;
        // It's a place within what was read. A broken exe could say it's longer than that.
        if (known == 0 || bytes <= 0 || at < 0 || at + bytes > about.byteSize()) return null;
        return about.asSlice(at, bytes);
    }
}
