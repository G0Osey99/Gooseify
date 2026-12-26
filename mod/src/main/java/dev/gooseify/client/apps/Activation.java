package dev.gooseify.client.apps;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

/**
 * Asks Windows for the sound of one process and all it has started. The answer comes on a thread of Windows' own, to a COM object of ours. There's one
 * of those for as long as the game runs, as Windows may hold on to it for longer than anybody here would know.
 */
final class Activation {
    /** AUDIOCLIENT_ACTIVATION_PARAMS: what kind it is, the process, and 0 for "with what it has started". */
    static final int PARAMS = 12, PARAMS_PROCESS = 4;
    /** PROPVARIANT, holding a blob: its type, its length and where it is. */
    static final int VARIANT = 24, VARIANT_LENGTH = 8, VARIANT_DATA = 16;
    private static final int PROCESS_LOOPBACK = 1;
    private static final short BLOB = 65;
    private static final int GET_RESULT = 3;
    private static final int OK = 0, NO_INTERFACE = 0x80004002, NO_POINTER = 0x80004003, UNEXPECTED = 0x8000FFFF;
    private static final long PATIENCE = TimeUnit.SECONDS.toNanos(5);

    private static final MethodHandle ACTIVATE = Windows.function("mmdevapi", "ActivateAudioInterfaceAsync", JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS);
    private static final MemorySegment DEVICE = Windows.text(Arena.global(), "VAD\\Process_Loopback");
    private static final MemorySegment ASKED = Arena.global().allocate(PARAMS, 8), VARIANT_OF_IT = variant(ASKED);
    private static final MemorySegment ANSWERED = handler();
    private static final Semaphore ANSWER = new Semaphore(0);

    private Activation() {
    }

    static MemorySegment variant(MemorySegment blob) {
        MemorySegment variant = Arena.global().allocate(VARIANT, 8);
        variant.set(JAVA_SHORT, 0, BLOB);
        variant.set(JAVA_INT, VARIANT_LENGTH, (int) blob.byteSize());
        variant.set(ADDRESS, VARIANT_DATA, blob);
        return variant;
    }

    /** An audio client that hears what the process plays, wherever it plays it. */
    static synchronized Com client(int pid) throws IOException {
        String what = "Windows can't record single apps here";
        try (Arena arena = Arena.ofConfined()) {
            ASKED.set(JAVA_INT, 0, PROCESS_LOOPBACK);
            ASKED.set(JAVA_INT, PARAMS_PROCESS, pid);
            ANSWER.drainPermits();
            MemorySegment out = arena.allocate(ADDRESS);
            int asked = (int) ACTIVATE.invokeExact(DEVICE, Com.Kind.CLIENT.id, VARIANT_OF_IT, ANSWERED, out);
            Com.check(asked, what);
            try (Com activating = new Com(Com.Kind.ACTIVATING, out)) {
                return answer(activating, arena, what);
            }
        } catch (IOException e) {
            throw e;
        } catch (Throwable e) {
            throw Com.unexpected(e);
        }
    }

    private static Com answer(Com activating, Arena arena, String what) throws IOException, InterruptedException {
        MemorySegment result = arena.allocateFrom(JAVA_INT, UNEXPECTED), out = arena.allocate(ADDRESS);
        long until = System.nanoTime() + PATIENCE;
        // An answer can also be a late one, to a question given up on. Then this one's isn't there yet, and Windows says so.
        while (ANSWER.tryAcquire(until - System.nanoTime(), TimeUnit.NANOSECONDS)) {
            if (activating.call(GET_RESULT, result, out) < 0) continue;
            Com.check(result.get(JAVA_INT, 0), what);
            try (Com unknown = new Com(Com.Kind.UNKNOWN, out)) {
                return unknown.as(Com.Kind.CLIENT, what);
            }
        }
        throw new IOException("Windows didn't answer");
    }

    /** IActivateAudioInterfaceCompletionHandler: a pointer to a table of four functions. */
    private static MemorySegment handler() {
        MemorySegment table = Arena.global().allocate(ADDRESS, 4), handler = Arena.global().allocate(ADDRESS);
        table.setAtIndex(ADDRESS, 0, function("query", MemorySegment.class, MemorySegment.class, MemorySegment.class));
        table.setAtIndex(ADDRESS, 1, function("keep", MemorySegment.class));
        table.setAtIndex(ADDRESS, 2, function("keep", MemorySegment.class));
        table.setAtIndex(ADDRESS, 3, function("answered", MemorySegment.class, MemorySegment.class));
        handler.set(ADDRESS, 0, table);
        return handler;
    }

    private static MemorySegment function(String name, Class<?>... arguments) {
        try {
            MethodHandle ours = MethodHandles.lookup().findStatic(Activation.class, name, MethodType.methodType(int.class, arguments));
            FunctionDescriptor shape = FunctionDescriptor.of(JAVA_INT);
            for (Class<?> ignored : arguments) shape = shape.appendArgumentLayouts(ADDRESS);
            return Linker.nativeLinker().upcallStub(ours, shape, Arena.global());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // Windows calls these. Anything thrown from one would end the game.

    private static int query(MemorySegment self, MemorySegment id, MemorySegment out) {
        try {
            if (out.address() == 0) return NO_POINTER;
            boolean known = id.address() != 0 && isOurs(id.reinterpret(16));
            out.reinterpret(ADDRESS.byteSize()).set(ADDRESS, 0, known ? self : MemorySegment.NULL);
            return known ? OK : NO_INTERFACE;
        } catch (Throwable e) {
            return UNEXPECTED;
        }
    }

    /** It can be called from any thread, which is what AGILE says. */
    static boolean isOurs(MemorySegment id) {
        for (Com.Kind kind : new Com.Kind[]{Com.Kind.UNKNOWN, Com.Kind.AGILE, Com.Kind.ACTIVATED}) if (id.mismatch(kind.id) == -1) return true;
        return false;
    }

    /** Both for one more user and one less: it's never freed, so nobody has to count. */
    private static int keep(MemorySegment self) {
        return 1;
    }

    private static int answered(MemorySegment self, MemorySegment activating) {
        try {
            ANSWER.release();
        } catch (Throwable e) {
            return UNEXPECTED;
        }
        return OK;
    }
}
