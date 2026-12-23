package dev.gooseify.core.net;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class NetTest {
    private static HttpServer server;
    private static String base;

    @BeforeAll
    static void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/echo", x -> {
            var h = x.getRequestHeaders();
            String body = x.getRequestMethod() + " " + h.getFirst("User-Agent") + " " + h.getFirst("API-Key") + " "
                    + new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            x.getResponseHeaders().add("RateLimit-Remaining", "7");
            reply(x, 200, body.getBytes(StandardCharsets.UTF_8));
        });
        server.createContext("/gzip", x -> gzip(x, "squeezed".getBytes(StandardCharsets.UTF_8)));
        server.createContext("/big", x -> reply(x, 200, new byte[4096]));
        // A hundred kilobytes of zeros, which is a few hundred bytes on the wire.
        server.createContext("/bomb", x -> gzip(x, new byte[100_000]));
        server.createContext("/missing", x -> reply(x, 404, new byte[0]));
        server.createContext("/slow", x -> {});
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static void reply(com.sun.net.httpserver.HttpExchange x, int status, byte[] body) throws IOException {
        x.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        try (OutputStream out = x.getResponseBody()) {
            out.write(body);
        }
    }

    private static void gzip(com.sun.net.httpserver.HttpExchange x, byte[] body) throws IOException {
        var bytes = new java.io.ByteArrayOutputStream();
        try (var out = new GZIPOutputStream(bytes)) {
            out.write(body);
        }
        x.getResponseHeaders().add("Content-Encoding", "gzip");
        reply(x, 200, bytes.toByteArray());
    }

    @AfterAll
    static void stop() {
        server.stop(0);
    }

    @Test
    void sendsAndReceives() {
        try (var http = new JdkHttp("1.2.3")) {
            var got = http.send(Http.Request.get(base + "/echo", Map.of("API-Key", "k")));
            assertEquals(200, got.status());
            assertEquals("GET Gooseify/1.2.3 k ", got.body());
            assertEquals(7, got.headerInt("ratelimit-remaining"));
            assertTrue(http.send(Http.Request.post(base + "/echo", "{\"a\":1}", Map.of())).body().endsWith("{\"a\":1}"));
            assertEquals("squeezed", http.send(Http.Request.get(base + "/gzip", Map.of())).body());
            assertEquals(404, http.send(Http.Request.get(base + "/missing", Map.of())).status());
        }
    }

    @Test
    void aReplyPastTheLimitFailsHoweverItIsPacked() {
        try (var http = new JdkHttp("1", Duration.ofSeconds(5), 1024)) {
            assertEquals(0, http.send(Http.Request.get(base + "/big", Map.of())).status());
            assertEquals(0, http.send(Http.Request.get(base + "/bomb", Map.of())).status());
            assertEquals("squeezed", http.send(Http.Request.get(base + "/gzip", Map.of())).body());
        }
        try (var http = new JdkHttp("1", Duration.ofSeconds(5), 4096)) {
            assertEquals(4096, http.send(Http.Request.get(base + "/big", Map.of())).body().length());
        }
    }

    @Test
    void failuresCarryNoUrlOrKey() {
        try (var http = new JdkHttp("1", Duration.ofMillis(200))) {
            for (String url : List.of(base + "/slow?key=secret", "http://[bad secret", "http://127.0.0.1:1/?key=secret")) {
                var got = http.send(Http.Request.get(url, Map.of()));
                assertEquals(0, got.status());
                assertFalse(got.error().contains("secret"), got.error());
                assertFalse(got.error().isEmpty());
            }
        }
        assertFalse(Http.Request.get("https://x/?key=secret", Map.of("API-Key", "secret")).toString().contains("secret"));
    }

    private static String releases(String... tags) {
        return "[" + String.join(",", java.util.Arrays.stream(tags)
                .map(t -> "{\"tag_name\":\"" + t + "\",\"prerelease\":" + t.contains("beta") + "}").toList()) + "]";
    }

    @Test
    void newerReleases() {
        assertEquals("", Updates.newer("v0.9.0-beta.1", releases("v0.9.0-beta.1")));
        assertEquals("v0.9.0-beta.2", Updates.newer("v0.9.0-beta.1", releases("v0.9.0-beta.2", "v0.9.0-beta.1")));
        assertEquals("v0.9.0-beta.10", Updates.newer("v0.9.0-beta.9", releases("v0.9.0-beta.10")));
        assertEquals("v0.9.0", Updates.newer("v0.9.0-beta.2", releases("v0.9.0")));
        assertEquals("", Updates.newer("v0.9.0", releases("v0.9.0-beta.2")));
        assertEquals("", Updates.newer("v1.0.0", releases("v1.1.0-beta.1")));
        assertEquals("v1.10.0", Updates.newer("v1.0.0", releases("v1.0.1", "v1.10.0", "v1.9.0")));
        assertEquals("", Updates.newer("v0.9.0-beta.1-4-gabc1234", releases("v0.9.0-beta.1")));
        assertEquals("v0.9.0-beta.2", Updates.newer("v0.9.0-beta.1-4-gabc1234-dirty", releases("v0.9.0-beta.2")));
        assertEquals("", Updates.newer("f92372c", releases("v1.0.0")));
        assertEquals("", Updates.newer("unknown", releases("v1.0.0")));
        for (String odd : List.of("{\"message\":\"rate limited\"}", "not json",
                "[1,{},{\"tag_name\":3},{\"tag_name\":\"nightly\"},{\"tag_name\":\"v9999999999.0.0\"}]",
                "[{\"tag_name\":\"v2.0.0\",\"draft\":true}]")) {
            assertEquals("", Updates.newer("v1.0.0", odd), odd);
        }
    }
}
