package io.removebackground.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regression test for the mail health indicator incident: a down/unreachable SMTP server
 * must never flip the aggregate /actuator/health (and therefore the Docker healthcheck)
 * to DOWN. Mail sending itself is unaffected by {@code management.health.mail.enabled}.
 *
 * <p>The Redis health indicator is disabled only for this test's context — this test is
 * about isolating the mail indicator's contribution, not asserting Redis availability in CI.
 * Uses a mock web environment (no real server socket) since this stack's sandbox doesn't
 * allow embedded Tomcat to bind a loopback connection.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "management.health.redis.enabled=false",
        // Required (no default in application.yml) just to let the context start.
        "app.jwt.secret=test-jwt-secret-at-least-32-bytes-long-for-hs256",
        // Deliberately unreachable — if the mail indicator were still contributing,
        // this would flip the aggregate status to DOWN.
        "spring.mail.host=localhost",
        "spring.mail.port=1",
        "spring.mail.username=test",
        "spring.mail.password=test",
})
class ActuatorHealthTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void healthEndpointIsUpDespiteUnreachableMailServer() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\"}"));
    }
}
