package dev.gooseify.client.account;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class LauncherLinkTest {
    private static LauncherLink invited(String line) {
        return LauncherLink.invited(new ByteArrayInputStream(line.getBytes(StandardCharsets.UTF_8)));
    }

    private static ServerSocket launcher() throws IOException {
        return new ServerSocket(0, 1, InetAddress.getByAddress(new byte[]{127, 0, 0, 1}));
    }

    /** Answers one call, and gives what was asked. A null reply hangs up. */
    private static CompletableFuture<String> answering(ServerSocket launcher, String reply) {
        return CompletableFuture.supplyAsync(() -> {
            try (var call = launcher.accept()) {
                String asked = new BufferedReader(new InputStreamReader(call.getInputStream(), StandardCharsets.UTF_8)).readLine();
                if (reply != null) call.getOutputStream().write((reply + "\n").getBytes(StandardCharsets.UTF_8));
                return asked;
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    void onlyAProperInvitationIsTaken() {
        for (String line : List.of("", "\n", "gooseify", "gooseify x secret\n", "gooseify 99999 secret\n", "other 25565 secret\n")) assertNull(invited(line), line);
        assertNotNull(invited("gooseify 25565 secret\n"));
    }

    @Test
    void getsSomeoneToPlayAs() throws Exception {
        try (ServerSocket launcher = launcher()) {
            var asked = answering(launcher, """
                    {"accounts":[{"uuid":"a","name":"Goose","active":false,"expired":true},{"uuid":"b","name":"Duck","active":true,"expired":false}],\
                    "session":{"name":"Duck","uuid":"b","token":"t0ken"}}""");
            var reply = invited("gooseify " + launcher.getLocalPort() + " s3cret\n").call("use", "b").answer();
            assertEquals("{\"secret\":\"s3cret\",\"do\":\"use\",\"uuid\":\"b\"}", asked.get());
            assertEquals(List.of(new LauncherLink.Account("a", "Goose", false, true), new LauncherLink.Account("b", "Duck", true, false)), reply.accounts());
            assertEquals(new LauncherLink.Player("Duck", "b", "t0ken"), reply.player());
            assertNull(reply.trouble());
            assertFalse(reply.toString().contains("t0ken"));
        }
    }

    @Test
    void passesOnWhatWentWrong() throws Exception {
        try (ServerSocket launcher = launcher()) {
            answering(launcher, "{\"accounts\":[],\"error\":{\"code\":\"offline\",\"title\":\"Couldn't connect\",\"detail\":\"Try again\"}}");
            var reply = invited("gooseify " + launcher.getLocalPort() + " s\n").call("add", null).answer();
            assertEquals(new LauncherLink.Trouble("offline", "Couldn't connect", "Try again"), reply.trouble());
            assertNull(reply.player());
        }
    }

    @Test
    void aClosedLauncherIsSaidSo() throws Exception {
        int port;
        try (ServerSocket launcher = launcher()) {
            port = launcher.getLocalPort();
            answering(launcher, null);
            assertEquals("closed", invited("gooseify " + port + " s\n").call("list", null).answer().trouble().code());
        }
        assertEquals("closed", invited("gooseify " + port + " s\n").call("list", null).answer().trouble().code());
    }

    @Test
    void hangingUpEndsTheWait() throws Exception {
        try (ServerSocket launcher = launcher()) {
            var call = invited("gooseify " + launcher.getLocalPort() + " s\n").call("add", null);
            var reply = CompletableFuture.supplyAsync(call::answer);
            try (var other = launcher.accept()) {
                call.hangUp();
                assertEquals("closed", reply.get().trouble().code());
            }
        }
    }
}
