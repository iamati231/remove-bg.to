package io.removebackground.api.controller;

import io.removebackground.api.model.User;
import io.removebackground.api.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.TestPropertySource;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** The upload size limit follows the plan, not the worker quality (Starter and Pro both get "pro"). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@TestPropertySource(properties = {
        "management.health.redis.enabled=false",
        "app.jwt.secret=test-jwt-secret-at-least-32-bytes-long-for-hs256",
        "spring.mail.host=localhost",
        "spring.mail.port=1",
        "spring.mail.username=test",
        "spring.mail.password=test",
        // Nothing listens on port 1: the rate limiters fail open and the worker call fails.
        "spring.data.redis.port=1",
        "app.worker.url=http://localhost:1",
        "app.storage.path=target/test-storage",
})
class PlanUploadLimitTest {

    @Autowired
    private JobController controller;

    @Autowired
    private UserRepository userRepository;

    @Test
    void starterStopsAt15Mb() throws IOException {
        Authentication starter = signedUp(User.Plan.STARTER);

        assertThat(body(upload(starter, 16))).contains("FILE_TOO_LARGE:big.png:15");
        assertThat(upload(starter, 14).getStatusCode().value()).isEqualTo(201);
    }

    @Test
    void proTakesMoreThanStarter() throws IOException {
        assertThat(upload(signedUp(User.Plan.PRO), 16).getStatusCode().value()).isEqualTo(201);
    }

    @Test
    void freeAccountsAndGuestsStopAt5Mb() throws IOException {
        assertThat(body(upload(signedUp(User.Plan.FREE), 6))).contains("FILE_TOO_LARGE:big.png:5");
        assertThat(body(upload(null, 6))).contains("FILE_TOO_LARGE:big.png:5");
    }

    @Test
    void tooManyPixelsAreRejectedForEveryPlan() throws IOException {
        var huge = new MockMultipartFile("files", "big.png", "image/png",
                io.removebackground.api.util.TestImages.pngHeader(20_000, 20_000));

        var response = controller.createJob(
                List.of(huge), signedUp(User.Plan.PRO), new MockHttpServletRequest());

        assertThat(body(response)).contains("IMAGE_TOO_LARGE");
    }

    private Authentication signedUp(User.Plan plan) {
        User user = new User(UUID.randomUUID() + "@example.com", "unused");
        user.setPlan(plan);
        userRepository.save(user);
        return new UsernamePasswordAuthenticationToken(user.getEmail(), null, List.of());
    }

    /** Uploads a real 1x1 PNG padded to the wanted size; decoders stop at the end of the image. */
    private ResponseEntity<?> upload(Authentication auth, int megabytes) throws IOException {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB), "png", png);
        byte[] bytes = Arrays.copyOf(png.toByteArray(), megabytes * 1024 * 1024);
        return controller.createJob(
                List.of(new MockMultipartFile("files", "big.png", "image/png", bytes)),
                auth, new MockHttpServletRequest());
    }

    private static String body(ResponseEntity<?> response) {
        return String.valueOf(response.getBody());
    }
}
