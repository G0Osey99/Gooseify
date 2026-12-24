package dev.gooseify.client.account;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The way back to the launcher that started this game, which keeps every sign-in. It wrote a port and a secret to our
 * standard input. Each call to that port is a line of JSON asking and one answering: {@code link.rs} is the other end.
 */
final class LauncherLink {
    record Account(String uuid, String name, boolean active, boolean expired) {
    }

    /** Someone to play as. */
    record Player(String name, String uuid, String token) {
        @Override
        public String toString() {
            return name + ", token hidden";
        }
    }

    record Trouble(String code, String title, String detail) {
    }

    /** Whatever wasn't in the answer is null. */
    record Reply(List<Account> accounts, Player player, Trouble trouble) {
    }

    private static final Reply NOBODY = new Reply(null, null,
            new Trouble("closed", "The launcher is closed", "Start the game from the Gooseify launcher to change accounts"));
    private static final int CONNECT_MS = 3000, ANSWER_MS = 120_000, SIGN_IN_MS = 330_000;

    private final InetSocketAddress address;
    private final String secret;

    private LauncherLink(InetSocketAddress address, String secret) {
        this.address = address;
        this.secret = secret;
    }

    /** Null when there's no invitation, as with an older launcher or in development. Never waits for one. */
    static LauncherLink invited(InputStream input) {
        try {
            // Reading more than there is could block, and on Windows that can stop other parts of the game from loading.
            String[] words = new String(input.readNBytes(input.available()), StandardCharsets.US_ASCII).strip().split(" ");
            if (words.length != 3 || !words[0].equals("gooseify")) return null;
            InetAddress here = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
            return new LauncherLink(new InetSocketAddress(here, Integer.parseInt(words[1])), words[2]);
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    Call call(String what, String uuid) {
        return new Call(what, uuid);
    }

    final class Call {
        private final JsonObject request = new JsonObject();
        private final int patience;
        private final Socket socket = new Socket(Proxy.NO_PROXY);

        private Call(String what, String uuid) {
            request.addProperty("secret", secret);
            request.addProperty("do", what);
            if (uuid != null) request.addProperty("uuid", uuid);
            patience = what.equals("add") ? SIGN_IN_MS : ANSWER_MS;
        }

        /** Waits for it, so not on the game's own thread. */
        Reply answer() {
            try (socket) {
                socket.connect(address, CONNECT_MS);
                socket.setSoTimeout(patience);
                socket.getOutputStream().write((request + "\n").getBytes(StandardCharsets.UTF_8));
                String line = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)).readLine();
                return line == null ? NOBODY : read(new JsonParser().parse(line).getAsJsonObject());
            } catch (IOException | RuntimeException e) {
                return NOBODY;
            }
        }

        /** The launcher stops waiting for a sign-in too. */
        void hangUp() {
            try {
                socket.close();
            } catch (IOException ignored) {
                // It's gone either way.
            }
        }
    }

    private static Reply read(JsonObject reply) {
        List<Account> accounts = new ArrayList<>();
        for (JsonElement each : reply.getAsJsonArray("accounts")) {
            JsonObject account = each.getAsJsonObject();
            accounts.add(new Account(text(account, "uuid"), text(account, "name"), account.get("active").getAsBoolean(), account.get("expired").getAsBoolean()));
        }
        JsonObject player = reply.getAsJsonObject("session"), error = reply.getAsJsonObject("error");
        return new Reply(accounts,
                player == null ? null : new Player(text(player, "name"), text(player, "uuid"), text(player, "token")),
                error == null ? null : new Trouble(text(error, "code"), text(error, "title"), text(error, "detail")));
    }

    private static String text(JsonObject from, String name) {
        return from.get(name).getAsString();
    }
}
