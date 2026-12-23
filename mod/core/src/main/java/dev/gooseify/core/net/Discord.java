package dev.gooseify.core.net;

import com.google.gson.JsonObject;
import dev.gooseify.core.util.Json;
import java.io.EOFException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Tells the Discord app on this computer what's being played, through the pipe it listens on. Nothing here goes on the
 * internet; Discord passes it on. Everything happens on a thread of its own, since a pipe can take as long as it likes.
 */
public final class Discord implements AutoCloseable {
    /** The two lines under the game's name, "" for none, and when playing started (milliseconds, 0: don't say). */
    public record Status(String details, String state, long since) {}

    private static final int HANDSHAKE = 0, FRAME = 1, CLOSE = 2, PING = 3, PONG = 4;
    private static final int PIPES = 10, LONGEST_FRAME = 1 << 20, LONGEST_LINE = 128;

    /** apart: the least time between two updates. again: how long until it looks for Discord, or checks it's still there. */
    record Pace(long apart, long again) {}

    private final String application;
    private final List<String> pipes;
    private final Pace pace;
    private Status wanted;
    private boolean closed;

    public Discord(String application) {
        this(application, pipes(), new Pace(4_000, 20_000));
    }

    Discord(String application, List<String> pipes, Pace pace) {
        this.application = application;
        this.pipes = pipes;
        this.pace = pace;
        Thread.ofPlatform().daemon().name("Gooseify Discord").start(this::run);
    }

    public synchronized void show(Status status) {
        if (status.equals(wanted)) return;
        wanted = status;
        notifyAll();
    }

    /** Discord takes the status away when the pipe closes. */
    @Override
    public synchronized void close() {
        closed = true;
        notifyAll();
    }

    // --- The thread ---

    private void run() {
        Pipe pipe = null;
        Status told = null;
        try {
            while (true) {
                Status next = next(told);
                if (next == null) return;
                try {
                    if (pipe == null) pipe = connect();
                    if (pipe != null) tell(pipe, next);
                } catch (IOException | RuntimeException e) {  // Discord closed, or won't have us
                    close(pipe);
                    pipe = null;
                }
                told = next;
                if (!pause(pace.apart)) return;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            close(pipe);
        }
    }

    /** Waits for something new to say, but not for ever: Discord may have been opened, or restarted. Null: closed. */
    private synchronized Status next(Status told) throws InterruptedException {
        long until = System.nanoTime() + pace.again * 1_000_000;
        while (!closed) {
            long left = (until - System.nanoTime()) / 1_000_000;
            if (wanted != null && (!Objects.equals(wanted, told) || left <= 0)) return wanted;
            wait(wanted == null ? 0 : left);
        }
        return null;
    }

    private synchronized boolean pause(long ms) throws InterruptedException {
        long until = System.nanoTime() + ms * 1_000_000;
        for (long left = ms; !closed && left > 0; left = (until - System.nanoTime()) / 1_000_000) wait(left);
        return !closed;
    }

    // --- Talking to Discord ---

    private Pipe connect() {
        for (String name : pipes) {
            Pipe pipe = null;
            try {
                pipe = open(name);
                if (pipe == null) continue;
                JsonObject hello = new JsonObject();
                hello.addProperty("v", 1);
                hello.addProperty("client_id", application);
                send(pipe, HANDSHAKE, Json.write(hello));
                answer(pipe);
                return pipe;
            } catch (IOException | RuntimeException e) {  // not this one
                close(pipe);
            }
        }
        return null;
    }

    private void tell(Pipe pipe, Status status) throws IOException {
        JsonObject activity = new JsonObject();
        line(activity, "details", status.details());
        line(activity, "state", status.state());
        if (status.since() > 0) {
            JsonObject times = new JsonObject();
            times.addProperty("start", status.since() / 1000);
            activity.add("timestamps", times);
        }
        JsonObject args = new JsonObject();
        args.addProperty("pid", ProcessHandle.current().pid());
        args.add("activity", activity);
        JsonObject command = new JsonObject();
        command.addProperty("cmd", "SET_ACTIVITY");
        command.add("args", args);
        command.addProperty("nonce", Long.toString(System.nanoTime()));
        send(pipe, FRAME, Json.write(command));
        answer(pipe);
    }

    /** Discord turns down a whole status when one line is a single letter, or too long. */
    private static void line(JsonObject activity, String name, String text) {
        if (text.length() >= 2) activity.addProperty(name, text.length() > LONGEST_LINE ? text.substring(0, LONGEST_LINE) : text);
    }

    private static void send(Pipe pipe, int kind, String text) throws IOException {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        ByteBuffer frame = ByteBuffer.allocate(8 + body.length).order(ByteOrder.LITTLE_ENDIAN);  // in one piece, or the pipe breaks
        pipe.write(frame.putInt(kind).putInt(body.length).put(body).array());
    }

    /** Discord answers everything. Reading its answer before saying more keeps the pipe from filling up. */
    private static void answer(Pipe pipe) throws IOException {
        while (true) {
            ByteBuffer head = ByteBuffer.wrap(pipe.read(8)).order(ByteOrder.LITTLE_ENDIAN);
            int kind = head.getInt(), length = head.getInt();
            if (length < 0 || length > LONGEST_FRAME) throw new IOException("Not Discord");
            String text = new String(pipe.read(length), StandardCharsets.UTF_8);
            switch (kind) {
                case FRAME -> {
                    return;
                }
                case PING -> send(pipe, PONG, text);
                case CLOSE -> throw new IOException("Discord said no: " + text);
                default -> {
                }
            }
        }
    }

    // --- Pipes ---

    private interface Pipe extends AutoCloseable {
        void write(byte[] bytes) throws IOException;

        byte[] read(int count) throws IOException;

        @Override
        void close() throws IOException;
    }

    /** Where Discord may be listening. A second Discord (its beta, say) takes the next number. */
    private static List<String> pipes() {
        Set<String> folders = new LinkedHashSet<>();
        if (System.getProperty("os.name").startsWith("Windows")) {
            folders.add("\\\\.\\pipe\\");
        } else {
            for (String name : new String[] {"XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP"}) {
                String folder = System.getenv(name);
                if (folder != null && !folder.isEmpty()) folders.add(folder.endsWith("/") ? folder : folder + "/");
            }
            folders.add("/tmp/");
        }
        return folders.stream().flatMap(f -> IntStream.range(0, PIPES).mapToObj(i -> f + "discord-ipc-" + i)).toList();
    }

    /** Null if there's nothing there. */
    private static Pipe open(String name) throws IOException {
        if (name.startsWith("\\\\")) return new NamedPipe(new RandomAccessFile(name, "rw"));
        if (!Files.exists(Path.of(name))) return null;
        SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX);
        try {
            channel.connect(UnixDomainSocketAddress.of(name));
            return new Socket(channel);
        } catch (IOException | RuntimeException e) {
            channel.close();
            throw e;
        }
    }

    private static void close(Pipe pipe) {
        try {
            if (pipe != null) pipe.close();
        } catch (IOException e) {
            // it was going away anyway
        }
    }

    private record NamedPipe(RandomAccessFile file) implements Pipe {
        @Override
        public void write(byte[] bytes) throws IOException {
            file.write(bytes);
        }

        @Override
        public byte[] read(int count) throws IOException {
            byte[] bytes = new byte[count];
            file.readFully(bytes);
            return bytes;
        }

        @Override
        public void close() throws IOException {
            file.close();
        }
    }

    private record Socket(SocketChannel channel) implements Pipe {
        @Override
        public void write(byte[] bytes) throws IOException {
            ByteBuffer left = ByteBuffer.wrap(bytes);
            while (left.hasRemaining()) channel.write(left);
        }

        @Override
        public byte[] read(int count) throws IOException {
            ByteBuffer into = ByteBuffer.allocate(count);
            while (into.hasRemaining()) if (channel.read(into) < 0) throw new EOFException();
            return into.array();
        }

        @Override
        public void close() throws IOException {
            channel.close();
        }
    }
}
