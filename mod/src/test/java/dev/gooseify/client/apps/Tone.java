package dev.gooseify.client.apps;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Another app on the computer, which plays a tone. See Tone.cs. */
final class Tone implements AutoCloseable {
    private static final Path COMPILER = Path.of(System.getenv().getOrDefault("SystemRoot", "C:\\Windows"), "Microsoft.NET", "Framework64", "v4.0.30319", "csc.exe");

    /** 0 if there's nothing to play on. */
    final int pid;
    private final Process process;
    private final BufferedReader out;
    private final Writer in;

    /**
     * @param hertz 0 for one that plays nothing itself
     * @param level of 100
     */
    Tone(Path exe, int hertz, int level) throws IOException {
        process = new ProcessBuilder(exe.toString(), hertz + "", level + "").redirectError(ProcessBuilder.Redirect.INHERIT).start();
        out = process.inputReader();
        in = process.outputWriter();
        String ready = out.readLine();
        pid = ready != null && ready.startsWith("ready ") ? (int) process.pid() : 0;
    }

    static Path make(Path folder, String name, String title) throws Exception {
        Path source = folder.resolve(name + ".cs"), exe = folder.resolve(name + ".exe");
        try (InputStream in = Tone.class.getResourceAsStream("Tone.cs")) {
            Files.writeString(source, new String(in.readAllBytes()).replace("TITLE", title));
        }
        Process compiler = new ProcessBuilder(COMPILER.toString(), "/nologo", "/out:" + exe, source.toString()).inheritIO().start();
        assertTrue(compiler.waitFor(60, TimeUnit.SECONDS));
        assertEquals(0, compiler.exitValue());
        return exe;
    }

    private String say(String what) throws IOException {
        in.write(what + "\n");
        in.flush();
        return out.readLine();
    }

    private long time(String answer) {
        return Long.parseLong(answer.substring(answer.indexOf(' ') + 1));
    }

    /** When its first frame came out of the speakers, by Windows' counter. */
    long play() throws IOException {
        return time(say("play"));
    }

    long stop() throws IOException {
        return time(say("stop"));
    }

    void volume(int level) throws IOException {
        say("volume|" + level);
    }

    /** Has it start another app, which plays at once. */
    long start(Path exe, int hertz, int level) throws IOException {
        assertTrue(say("start|" + exe + "|" + hertz + " " + level).startsWith("started ready"));
        return time(out.readLine());
    }

    /** It closes when nobody talks to it any more, and so do the ones it started. */
    @Override
    public void close() throws IOException {
        in.close();
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS)) process.destroyForcibly();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
