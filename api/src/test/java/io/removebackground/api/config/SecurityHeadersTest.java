package io.removebackground.api.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Regression test for the duplicate-header incident: Caddy sets its own
 * X-Frame-Options and X-Content-Type-Options (see Caddyfile) and is the single
 * source of truth for them. Spring Security must not also add its own copies —
 * production was observed serving "X-Frame-Options: DENY, SAMEORIGIN" and
 * "X-Content-Type-Options: nosniff, nosniff" before this fix.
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
})
class SecurityHeadersTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void springSecurityDoesNotAddItsOwnFrameOptionsOrContentTypeOptions() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-Frame-Options"))
                .andExpect(header().doesNotExist("X-Content-Type-Options"));
    }

    @Test
    void theApiTakesNoYaml() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType("application/yaml")
                        .content("email: nobody@example.test\npassword: wrong-pass-1\n"))
                .andExpect(status().isUnsupportedMediaType());
    }
}
