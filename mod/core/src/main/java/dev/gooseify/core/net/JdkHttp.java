package dev.gooseify.core.net;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/** {@link Http} on java.net.http. {@link #close} cuts short what's in progress; nothing starts after it. */
public final class JdkHttp implements Http, AutoCloseable {
    private final HttpClient client;
    private final String userAgent;
    private final Duration timeout;
    private volatile boolean closed;

    public JdkHttp(String version) {
        this(version, Duration.ofSeconds(15));
    }

    JdkHttp(String version, Duration timeout) {
        this.userAgent = "Gooseify/" + version;
        this.timeout = timeout;
        this.client = HttpClient.newBuilder()
                .connectTimeout(timeout)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    public Response send(Request request) {
        if (closed) return Response.failed("closed");
        try {
            var reply = client.sendAsync(build(request), HttpResponse.BodyHandlers.ofByteArray());
            // The request timeout covers the headers; this also ends a reply that stalls halfway.
            var response = reply.orTimeout(timeout.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS).join();
            Map<String, String> headers = new HashMap<>();
            response.headers().map().forEach((k, v) -> headers.put(k, String.join(", ", v)));
            return new Response(response.statusCode(), text(response), headers, "");
        } catch (RuntimeException | IOException e) {
            // The class only: a message can quote the URL, and a URL can carry a key.
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return Response.failed(cause.getClass().getSimpleName());
        }
    }

    private HttpRequest build(Request r) {
        var b = HttpRequest.newBuilder(URI.create(r.url())).timeout(timeout)
                .header("User-Agent", userAgent).header("Accept-Encoding", "gzip");
        r.headers().forEach(b::header);
        if (r.method().equals("POST")) {
            b.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(r.body()));
        }
        return b.build();
    }

    private static String text(HttpResponse<byte[]> response) throws IOException {
        byte[] body = response.body();
        if (response.headers().firstValue("Content-Encoding").orElse("").equalsIgnoreCase("gzip")) {
            try (var in = new GZIPInputStream(new ByteArrayInputStream(body))) {
                body = in.readAllBytes();
            }
        }
        return new String(body, StandardCharsets.UTF_8);
    }

    @Override
    public void close() {
        closed = true;
        client.shutdownNow();
    }
}
