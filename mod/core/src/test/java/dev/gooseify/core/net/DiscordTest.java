package dev.gooseify.core.net;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import dev.gooseify.core.util.Json;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

@Timeout(60)
class DiscordTest {
    private static final Discord.Pace FAST = new Discord.Pace(20, 200);
    private static final String READY = "{\"cmd\":\"DISPATCH\",\"evt\":\"READY\"}";

    @TempDir
    Path folder;

    private record Frame(int kind, JsonElement body) {}

    private static Frame read(SocketChannel from) throws IOException {
        ByteBuffer head = fill(from, 8);
        int kind = head.getInt();
        return new Frame(kind, Json.parse(StandardCharsets.UTF_8.decode(fill(from, head.getInt())).toString()));
    }

    private static ByteBuffer fill(SocketChannel from, int count) throws IOException {
        ByteBuffer bytes = ByteBuffer.allocate(count).order(ByteOrder.LITTLE_ENDIAN);
        while (bytes.hasRemaining()) if (from.read(bytes) < 0) throw new IOException("closed");
        return bytes.flip();
    }

    private static void write(SocketChannel to, int kind, String text) throws IOException {
        byte[] body = text.getBytes(StandardCharsets.UTF_8);
        to.write(ByteBuffer.allocate(8 + body.length).order(ByteOrder.LITTLE_ENDIAN).putInt(kind).putInt(body.length).put(body).flip());
    }

    private static ServerSocketChannel listen(Path at) throws IOException {
        return ServerSocketChannel.open(StandardProtocolFamily.UNIX).bind(UnixDomainSocketAddress.of(at));
    }

    private static JsonElement activity(Frame frame) {
        assertEquals(1, frame.kind);
        assertEquals("SET_ACTIVITY", Json.str(frame.body, "cmd"));
        assertFalse(Json.str(frame.body, "nonce").isEmpty());
        JsonElement args = Json.get(frame.body, "args");
        assertEquals(ProcessHandle.current().pid(), Json.whole(args, "pid"));
        return Json.get(args, "activity");
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void saysWhatIsPlayed() throws Exception {
        Path pipe = folder.resolve("d1");
        try (ServerSocketChannel server = listen(pipe); Discord discord = new Discord("42", List.of(folder.resolve("d0").toString(), pipe.toString()), FAST)) {
            discord.show(new Discord.Status("Bed Wars", "On Hypixel", 1_700_000_000_123L));
            try (SocketChannel app = server.accept()) {
                Frame hello = read(app);
                assertEquals(0, hello.kind);
                assertEquals("42", Json.str(hello.body, "client_id"));
                assertEquals(1, Json.integer(hello.body, "v", 0));
                write(app, 1, READY);

                JsonElement playing = activity(read(app));
                assertEquals("Bed Wars", Json.str(playing, "details"));
                assertEquals("On Hypixel", Json.str(playing, "state"));
                assertEquals(1_700_000_000L, Json.whole(Json.get(playing, "timestamps"), "start"));
                write(app, 3, "{\"n\":1}");  // a ping before the answer
                assertEquals(4, read(app).kind);
                write(app, 1, "{}");

                discord.show(new Discord.Status("In the menus", "", 0));
                JsonElement menus = activity(read(app));
                assertEquals("In the menus", Json.str(menus, "details"));
                assertFalse(Json.has(menus, "state"));
                assertFalse(Json.has(menus, "timestamps"));
                write(app, 1, "{}");

                discord.close();
                assertThrows(IOException.class, () -> {
                    while (true) {  // it may have been checking whether we're still here
                        read(app);
                        write(app, 1, "{}");
                    }
                });
            }
        }
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void findsDiscordAgainAfterARestart() throws Exception {
        Path pipe = folder.resolve("d");
        try (Discord discord = new Discord("42", List.of(pipe.toString()), FAST)) {
            discord.show(new Discord.Status("Bed Wars", "", 0));
            for (int time = 0; time < 2; time++) {
                try (ServerSocketChannel server = listen(pipe); SocketChannel app = server.accept()) {
                    assertEquals(0, read(app).kind);
                    write(app, 1, READY);
                    assertEquals("Bed Wars", Json.str(activity(read(app)), "details"));
                }
                Files.deleteIfExists(pipe);
            }
        }
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void triesTheNextPipeWhenTurnedDown() throws Exception {
        Path no = folder.resolve("d0"), yes = folder.resolve("d1");
        try (ServerSocketChannel first = listen(no); ServerSocketChannel second = listen(yes);
                Discord discord = new Discord("42", List.of(no.toString(), yes.toString()), FAST)) {
            discord.show(new Discord.Status("x", "y".repeat(300), 0));
            try (SocketChannel app = first.accept()) {
                read(app);
                write(app, 2, "{\"code\":4000}");
            }
            try (SocketChannel app = second.accept()) {
                read(app);
                write(app, 1, READY);
                JsonElement playing = activity(read(app));
                assertFalse(Json.has(playing, "details"));
                assertEquals(128, Json.str(playing, "state").length());
            }
        }
    }

    /** Windows' pipes aren't sockets, so they get a try with a real one, made by PowerShell. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void windowsPipe() throws Exception {
        String name = "gooseify-test-" + ProcessHandle.current().pid();
        Path script = folder.resolve("pipe.ps1");
        Files.writeString(script, """
                $pipe = New-Object System.IO.Pipes.NamedPipeServerStream('%s', [System.IO.Pipes.PipeDirection]::InOut)
                [Console]::Out.WriteLine('listening')
                $pipe.WaitForConnection()
                $in = New-Object System.IO.BinaryReader($pipe)
                $out = New-Object System.IO.BinaryWriter($pipe)
                foreach ($i in 1..2) {
                  $kind = $in.ReadInt32()
                  $text = [System.Text.Encoding]::UTF8.GetString($in.ReadBytes($in.ReadInt32()))
                  $body = [System.Text.Encoding]::UTF8.GetBytes('{}')
                  $out.Write([int]1)
                  $out.Write([int]$body.Length)
                  $out.Write($body)
                  $out.Flush()
                  [Console]::Out.WriteLine("$kind $text")
                }
                """.formatted(name));
        Process shell = new ProcessBuilder("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", script.toString())
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (var said = shell.inputReader(StandardCharsets.UTF_8); Discord discord = new Discord("42", List.of("\\\\.\\pipe\\" + name), FAST)) {
            assertEquals("listening", said.readLine());
            discord.show(new Discord.Status("Bed Wars", "On Hypixel", 0));
            String hello = said.readLine(), playing = said.readLine();
            assertTrue(hello.startsWith("0 {") && hello.contains("\"client_id\":\"42\""), hello);
            assertTrue(playing.startsWith("1 {") && playing.contains("\"details\":\"Bed Wars\""), playing);
            assertTrue(shell.waitFor(20, TimeUnit.SECONDS));
        } finally {
            shell.destroyForcibly();
        }
    }
}
