package io.removebackground.api.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A rejected request answers with its own status, also to guests, and says nothing more about the failure.
 * Needs a real servlet container: MockMvc does not forward to the error page.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
        "management.health.redis.enabled=false",
        "app.jwt.secret=test-jwt-secret-at-least-32-bytes-long-for-hs256",
        "spring.mail.host=localhost",
        "spring.mail.port=1",
        "spring.mail.username=test",
        "spring.mail.password=test",
        // Nothing listens on port 1: the rate limiters fail open.
        "spring.data.redis.port=1",
        "app.worker.url=http://localhost:1",
        "app.storage.path=target/test-storage",
        "spring.servlet.multipart.max-file-size=1KB",
})
class ErrorStatusTest {

    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    @LocalServerPort
    private int port;

    @Test
    void brokenJsonIsABadRequest() throws Exception {
        HttpResponse<String> response = post("/api/v1/auth/login", "application/json", "{");
        assertPlainError(response, 400);
        assertThat(response.body()).contains("\"status\":400");
    }

    @Test
    void tooLargeFileIsAPayloadTooLarge() throws Exception {
        String body = "--x\r\nContent-Disposition: form-data; name=\"files\"; filename=\"a.png\"\r\n\r\n"
                + "a".repeat(2048) + "\r\n--x--\r\n";
        assertPlainError(post("/api/v1/jobs", "multipart/form-data; boundary=x", body), 413);
    }

    @Test
    void wrongContentTypeIsUnsupported() throws Exception {
        HttpResponse<String> response = post("/api/v1/auth/login", "text/plain", "x");
        assertPlainError(response, 415);
        assertThat(response.body()).contains("\"status\":415");
    }

    /** A GIF and a BMP on which the JDK decoders throw instead of reporting an unreadable file. */
    @Test
    void damagedImagesAreUnreadable() throws Exception {
        String[] images = {
                "R0lGODlhBAAEAPAAAAAAAAAAACwAAAAABAAAAEAICQABCBxIsCCAgAA7",
                "Qk1mAAAAAAAAADYAANwoAAAABAAAAAQAAAABABgAAAAAADAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAADVAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"};

        for (String image : images) {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            body.write(("--x\r\nContent-Disposition: form-data; name=\"files\"; filename=\"a.png\"\r\n"
                    + "Content-Type: image/png\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            body.write(Base64.getDecoder().decode(image));
            body.write("\r\n--x--\r\n".getBytes(StandardCharsets.US_ASCII));
            HttpResponse<String> response = send(HttpRequest.newBuilder(uri("/api/v1/jobs"))
                    .header("Content-Type", "multipart/form-data; boundary=x")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())));

            assertThat(response.statusCode()).isEqualTo(400);
            assertThat(response.body()).contains("\"error\":\"UNREADABLE_IMAGE:a.png\"");
        }
    }

    @Test
    void protectedRoutesStayClosedToGuests() throws Exception {
        assertThat(get("/api/v1/keys/me").statusCode()).isEqualTo(403);
        assertThat(get("/api/v1/admin/users").statusCode()).isEqualTo(403);
        assertThat(get("/error").statusCode()).isEqualTo(403);
    }

    private void assertPlainError(HttpResponse<String> response, int status) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.body()).doesNotContain("\"message\"", "\"exception\"", "\"trace\"");
    }

    private HttpResponse<String> post(String path, String contentType, String body)
            throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(uri(path))
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofString(body)));
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(uri(path)));
    }

    private HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }
}
