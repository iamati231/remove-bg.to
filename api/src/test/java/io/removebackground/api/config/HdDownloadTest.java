package io.removebackground.api.config;

import io.removebackground.api.model.Job;
import io.removebackground.api.model.User;
import io.removebackground.api.repository.UserRepository;
import io.removebackground.api.security.JwtUtil;
import io.removebackground.api.service.JobService;
import io.removebackground.api.service.WorkerClient;
import jakarta.servlet.AsyncEvent;
import jakarta.servlet.AsyncListener;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.mock.web.MockAsyncContext;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The HD download answers through a second, asynchronous pass of the security filter chain,
 * which has to know the same user as the first one.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "management.health.redis.enabled=false",
        "app.jwt.secret=test-jwt-secret-at-least-32-bytes-long-for-hs256",
        "spring.mail.host=localhost",
        "spring.mail.port=1",
        "spring.mail.username=test",
        "spring.mail.password=test",
        // Nothing listens on port 1: the token blacklist fails open.
        "spring.data.redis.port=1",
        "app.storage.path=target/test-storage",
})
class HdDownloadTest {

    private static final byte[] HD = {4, 5, 6};

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JobService jobService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtUtil jwtUtil;

    @MockitoBean
    private WorkerClient workerClient;

    @Test
    void freeUserGetsTheHdFileOfTheirJob() throws Exception {
        when(workerClient.processImage(any(), any(), any())).thenReturn(HD);
        String email = signedUp();
        Job job = jobService.createJobFromBytes(new byte[] {1, 2, 3}, "a.png", "free", email);

        MockHttpServletResponse response = postHd(email, job.getId(), job.getFiles().get(0).getId());

        var creditUsedAt = userRepository.findByEmailIgnoreCase(email).orElseThrow().getHdCreditUsedAt();
        assertSoftly(softly -> {
            softly.assertThat(response.getStatus()).as("status, credit used at %s", creditUsedAt).isEqualTo(200);
            softly.assertThat(response.getContentAsByteArray()).isEqualTo(HD);
            softly.assertThat(creditUsedAt).isNotNull();
        });
    }

    @Test
    void unknownJobIsNotFoundForALoggedInUser() throws Exception {
        MockHttpServletResponse response = postHd(signedUp(), "no-such-job", "no-such-file");

        assertThat(response.getStatus()).isEqualTo(404);
    }

    @Test
    void aDownloadThatTimedOutKeepsTheCredit() throws Exception {
        var workerDone = new CountDownLatch(1);
        when(workerClient.processImage(any(), any(), any())).thenAnswer(call -> {
            workerDone.await();
            return HD;
        });
        String email = signedUp();
        // Used last month: only charging and refunding this month's download turns the stamp into null.
        User user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        user.setHdCreditUsedAt(Instant.now().minus(40, ChronoUnit.DAYS));
        userRepository.save(user);
        Job job = jobService.createJobFromBytes(new byte[] {1, 2, 3}, "a.png", "free", email);
        MvcResult started = startHd(email, job.getId(), job.getFiles().get(0).getId());

        // The container gives up (130 s) while the worker is still busy.
        MockAsyncContext async = (MockAsyncContext) started.getRequest().getAsyncContext();
        for (AsyncListener listener : async.getListeners()) {
            listener.onTimeout(new AsyncEvent(async));
        }
        workerDone.countDown();

        await().untilAsserted(() -> assertThat(
                userRepository.findByEmailIgnoreCase(email).orElseThrow().getHdCreditUsedAt()).isNull());
        MockHttpServletResponse response = mockMvc.perform(asyncDispatch(started)).andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(504);
    }

    private String signedUp() {
        String email = UUID.randomUUID() + "@example.com";
        userRepository.save(new User(email, "unused"));
        return email;
    }

    /** Runs both passes, as a servlet container does, and returns what the client gets. */
    private MockHttpServletResponse postHd(String email, String jobId, String fileId) throws Exception {
        return mockMvc.perform(asyncDispatch(startHd(email, jobId, fileId))).andReturn().getResponse();
    }

    private MvcResult startHd(String email, String jobId, String fileId) throws Exception {
        return mockMvc.perform(post("/api/v1/jobs/{jobId}/files/{fileId}/hd", jobId, fileId)
                        .cookie(new Cookie("auth_token", jwtUtil.generate(email))))
                .andExpect(status().isOk())
                .andExpect(request().asyncStarted())
                .andReturn();
    }
}
