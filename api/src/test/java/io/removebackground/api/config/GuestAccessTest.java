package io.removebackground.api.config;

import io.removebackground.api.model.Job;
import io.removebackground.api.service.JobService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Guests (no login) use URL upload, load the original of their own job and delete it.
 * Jobs of an account stay closed to them.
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
        // Nothing listens on port 1: the rate limiters fail open and the worker call fails.
        "spring.data.redis.port=1",
        "app.worker.url=http://localhost:1",
        "app.storage.path=target/test-storage",
})
class GuestAccessTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JobService jobService;

    @Test
    void guestMayStartAJobFromAUrl() throws Exception {
        // An empty body reaches the controller without fetching anything.
        mockMvc.perform(post("/api/v1/jobs/from-url").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("MISSING_URL"));
    }

    @Test
    void guestMayLoadTheOriginalAndDeleteTheirJob() throws Exception {
        Job job = createJob(null);
        String jobUrl = "/api/v1/jobs/" + job.getId();

        mockMvc.perform(get(jobUrl + "/files/" + job.getFiles().get(0).getId() + "/input"))
                .andExpect(status().isOk());
        mockMvc.perform(delete(jobUrl)).andExpect(status().isNoContent());
        assertThat(jobService.getJob(job.getId())).isEmpty();
    }

    @Test
    void accountJobsStayClosedToGuests() throws Exception {
        Job job = createJob("owner@example.com");
        String jobUrl = "/api/v1/jobs/" + job.getId();
        String fileUrl = jobUrl + "/files/" + job.getFiles().get(0).getId();

        mockMvc.perform(get(fileUrl + "/input")).andExpect(status().isForbidden());
        mockMvc.perform(delete(jobUrl)).andExpect(status().isForbidden());
        mockMvc.perform(post(fileUrl + "/hd")).andExpect(status().isForbidden());
        assertThat(jobService.getJob(job.getId())).isPresent();
    }

    private Job createJob(String ownerEmail) throws IOException {
        return jobService.createJobFromBytes(new byte[] {1, 2, 3}, "a.png", "free", ownerEmail);
    }
}
