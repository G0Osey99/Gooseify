package dev.gooseify.core.util;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.function.Supplier;

/**
 * Reading and writing this module's files. Two games can share them, so whoever saves holds {@link #locked},
 * reads what's there and changes only its own part. All of it blocks: never call from the render thread.
 */
public final class Store {
    public enum Result { OK, MISSING, BUSY }

    /** BUSY: there is a file, but it can't be read right now, so it must not be overwritten. */
    public record Read(Result result, String text) {}

    private static final Object PROCESS = new Object();
    private final Path folder;

    public Store(Path folder) {
        this.folder = folder;
    }

    public Path folder() { return folder; }
    public Path file(String name) { return folder.resolve(name); }

    public Read read(String name) {
        try {
            // Bytes that aren't UTF-8 are repaired rather than refused.
            return new Read(Result.OK, new String(Files.readAllBytes(file(name)), StandardCharsets.UTF_8));
        } catch (NoSuchFileException e) {
            return new Read(Result.MISSING, "");
        } catch (IOException e) {
            return new Read(Result.BUSY, "");
        }
    }

    /** To a temporary file, then swapped in. False if it couldn't be done. */
    public boolean write(String name, String text) {
        Path target = file(name), temp = null;
        try {
            Files.createDirectories(target.getParent());
            temp = Files.createTempFile(target.getParent(), "write", ".tmp");
            Files.write(temp, text.getBytes(StandardCharsets.UTF_8));
            move(temp, target);
            return true;
        } catch (IOException e) {
            delete(temp);
            return false;
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Moves a file that makes no sense out of the way, so what's in it can still be rescued. */
    public void setAside(String name) {
        String stem = name.replaceFirst("\\.json$", "");
        try {
            Files.move(file(name), file(stem + ".damaged-" + System.currentTimeMillis() + ".json"));
        } catch (IOException e) {
            // Left where it is; the next save writes over it.
        }
    }

    public void delete(String name) {
        delete(file(name));
    }

    private static void delete(Path file) {
        try {
            if (file != null) Files.deleteIfExists(file);
        } catch (IOException e) {
            // Nothing to do about it.
        }
    }

    public <T> T locked(Supplier<T> work) {
        synchronized (PROCESS) {
            try {
                Files.createDirectories(folder);
                try (FileChannel channel = FileChannel.open(file("gooseify.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                        var held = channel.lock()) {
                    return work.get();
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
