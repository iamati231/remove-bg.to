package io.removebackground.api.controller;

import io.removebackground.api.model.User;
import io.removebackground.api.repository.UserRepository;
import io.removebackground.api.security.JwtUtil;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** First and last name have a maximum length. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "management.health.redis.enabled=false",
        "app.jwt.secret=test-jwt-secret-at-least-32-bytes-long-for-hs256",
        "spring.mail.host=localhost",
        "spring.mail.port=1",
        "spring.mail.username=test",
        "spring.mail.password=test",
        "spring.data.redis.port=1",
        "app.worker.url=http://localhost:1",
        "app.storage.path=target/test-storage",
})
class ProfileNameTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private JwtUtil jwtUtil;

    @Test
    void namesUpToTheMaximumAreStored() throws Exception {
        User user = account();
        String name = "a".repeat(100);

        save(user, "  " + name + "  ", name).andExpect(status().isOk());

        User stored = users.findById(user.getId()).orElseThrow();
        assertThat(stored.getFirstName()).isEqualTo(name);
        assertThat(stored.getLastName()).isEqualTo(name);
    }

    @Test
    void longerNamesAreRefused() throws Exception {
        User user = account();
        String tooLong = "a".repeat(101);

        for (String[] names : new String[][] {{tooLong, "b"}, {"b", tooLong}}) {
            save(user, names[0], names[1])
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("NAME_TOO_LONG"));
        }

        User stored = users.findById(user.getId()).orElseThrow();
        assertThat(stored.getFirstName()).isNull();
        assertThat(stored.getLastName()).isNull();
    }

    private User account() {
        return users.save(new User(UUID.randomUUID() + "@example.test", "hash"));
    }

    private ResultActions save(User user, String firstName, String lastName) throws Exception {
        return mockMvc.perform(put("/api/v1/auth/profile")
                .cookie(new Cookie("auth_token", jwtUtil.generate(user.getEmail())))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"firstName\":\"" + firstName + "\",\"lastName\":\"" + lastName + "\"}"));
    }
}
