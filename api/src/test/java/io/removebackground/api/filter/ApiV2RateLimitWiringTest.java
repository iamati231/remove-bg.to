package io.removebackground.api.filter;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.context.TestPropertySource;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.SoftAssertions.assertSoftly;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The limits must sit in front of every spelling of their routes, on a real servlet container. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
        "management.health.redis.enabled=false",
        "app.jwt.secret=test-jwt-secret-at-least-32-bytes-long-for-hs256",
        "spring.mail.host=localhost",
        "spring.mail.port=1",
        "spring.mail.username=test",
        "spring.mail.password=test",
        "app.worker.url=http://localhost:1",
        "app.storage.path=target/test-storage",
})
class ApiV2RateLimitWiringTest {

    @LocalServerPort
    private int port;

    @MockitoBean
    private StringRedisTemplate redis;

    @Test
    @SuppressWarnings("unchecked")
    void callsOverTheLimitNeverReachTheController() throws Exception {
        ValueOperations<String, String> counter = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(counter);
        when(counter.increment(anyString())).thenReturn(61L);

        // %76 is "v", %6A is "j": Spring routes both to the same controller, so both must be limited.
        String[] paths = {"/api/v2/remove-background", "/api/v2/process", "/api/%762/remove-background", "/api/v1/%6Aobs"};
        assertSoftly(softly -> {
            for (String path : paths) {
                softly.assertThat(statusOf(path)).as(path).isEqualTo(429);
            }
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void profileAndCheckoutAreLimitedAndSignOutNeverIs() {
        ValueOperations<String, String> counter = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(counter);
        when(counter.increment(anyString())).thenReturn(61L);

        assertSoftly(softly -> {
            for (String path : new String[]{"/api/v1/auth/profile", "/api/v1/auth/%70rofile"}) {
                softly.assertThat(statusOf("PUT", path)).as(path).isEqualTo(429);
            }
            for (String path : new String[]{"/api/v1/user/checkout", "/api/v1/%75ser/checkout"}) {
                softly.assertThat(statusOf("POST", path)).as(path).isEqualTo(429);
            }
            softly.assertThat(statusOf("POST", "/api/v1/auth/logout")).isEqualTo(200);
        });
    }

    /** A call without a sign-in. */
    private int statusOf(String method, String path) {
        return send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString("{}"))
                .build());
    }

    /** A call without a key: the controller would answer 401. */
    private int statusOf(String path) {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "multipart/form-data; boundary=x")
                .POST(HttpRequest.BodyPublishers.ofString(
                        "--x\r\nContent-Disposition: form-data; name=\"image_url\"\r\n\r\n"
                                + "https://example.com/a.png\r\n--x--\r\n"))
                .build();
        return send(request);
    }

    private static int send(HttpRequest request) {
        try {
            return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
