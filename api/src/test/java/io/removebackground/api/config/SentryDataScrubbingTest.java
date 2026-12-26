package io.removebackground.api.config;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import io.sentry.Sentry;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.GZIPInputStream;

import static org.assertj.core.api.SoftAssertions.assertSoftly;

/** Nothing sent to Sentry may carry the session cookie or the Authorization header. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(SentryDataScrubbingTest.TestController.class)
@TestPropertySource(properties = {
        "management.health.redis.enabled=false",
        "app.jwt.secret=test-jwt-secret-at-least-32-bytes-long-for-hs256",
        "spring.mail.host=localhost",
        "spring.mail.port=1",
        "spring.mail.username=test",
        "spring.mail.password=test",
        "app.storage.path=target/test-storage",
        "sentry.traces-sample-rate=1.0",
})
class SentryDataScrubbingTest {

    private static final List<String> ENVELOPES = new CopyOnWriteArrayList<>();
    private static final HttpServer SENTRY_STUB = startSentryStub();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void sentryDsn(DynamicPropertyRegistry registry) {
        registry.add("sentry.dsn", () -> "http://key@127.0.0.1:" + SENTRY_STUB.getAddress().getPort() + "/1");
    }

    @AfterAll
    static void shutDown() {
        Sentry.close();
        SENTRY_STUB.stop(0);
    }

    /** Two requests: an event and the transaction of the same request share one request object. */
    @Test
    void eventsAndTransactionsCarryNoCredentials() throws Exception {
        call("/api/v1/auth/test-success");
        call("/api/v1/auth/test-failure");

        String transaction = envelopeWith("transaction", "test-success");
        String event = envelopeWith("event", "test-failure");
        assertSoftly(softly -> {
            for (String sent : List.of(transaction, event)) {
                softly.assertThat(sent)
                        .contains("agent-marker")
                        .doesNotContain("cookie-marker", "key-marker", "\"cookies\"");
            }
        });
    }

    private void call(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Cookie", "auth_token=cookie-marker")
                .header("Authorization", "Bearer rmbg_key-marker")
                .header("User-Agent", "agent-marker")
                .build();
        HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding());
    }

    private static String envelopeWith(String itemType, String path) throws InterruptedException {
        for (int attempt = 0; attempt < 100; attempt++) {
            for (String envelope : ENVELOPES) {
                if (envelope.contains("\"type\":\"" + itemType + "\"") && envelope.contains(path)) return envelope;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("No " + itemType + " for " + path + " reached the Sentry stub");
    }

    private static HttpServer startSentryStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                InputStream body = exchange.getRequestBody();
                if ("gzip".equals(exchange.getRequestHeaders().getFirst("Content-Encoding"))) {
                    body = new GZIPInputStream(body);
                }
                ENVELOPES.add(new String(body.readAllBytes(), StandardCharsets.UTF_8));
                exchange.sendResponseHeaders(200, -1);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @RestController
    static class TestController {
        @GetMapping("/api/v1/auth/test-success")
        void succeed() {
        }

        @GetMapping("/api/v1/auth/test-failure")
        void fail() {
            throw new IllegalStateException("test failure");
        }
    }
}
