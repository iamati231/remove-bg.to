package io.removebackground.api.controller;

import com.stripe.net.Webhook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Calls without a valid signature are limited; what Stripe signed is never refused. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "management.health.redis.enabled=false",
        "app.jwt.secret=test-jwt-secret-at-least-32-bytes-long-for-hs256",
        "spring.mail.host=localhost",
        "spring.mail.port=1",
        "spring.mail.username=test",
        "spring.mail.password=test",
        "app.storage.path=target/test-storage",
        "app.stripe.webhook-secret=" + WebhookLimitTest.SECRET,
})
class WebhookLimitTest {

    static final String SECRET = "whsec_test";
    private static final String BAD_SIGNATURE = "t=1,v1=00";
    private static final String EVENT = """
            {"id":"evt_1","object":"event","api_version":"2025-01-27.acacia","type":"customer.created",\
            "data":{"object":{"object":"customer"}}}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StringRedisTemplate redis;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void countLikeRedis() {
        Map<String, Long> counters = new HashMap<>();
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.increment(anyString())).thenAnswer(call -> counters.merge(call.getArgument(0), 1L, Long::sum));
        when(values.get(anyString())).thenAnswer(call -> {
            Long count = counters.get(call.<String>getArgument(0));
            return count == null ? null : count.toString();
        });
    }

    @Test
    void badSignaturesAreRefusedAfterTenButASignedEventStillGetsThrough() throws Exception {
        for (int call = 0; call < 10; call++) {
            assertThat(status(EVENT, BAD_SIGNATURE)).isEqualTo(400);
        }
        assertThat(status(EVENT, BAD_SIGNATURE)).isEqualTo(429);

        long now = Instant.now().getEpochSecond();
        String signature = Webhook.Util.computeHmacSha256(SECRET, now + "." + EVENT);
        assertThat(status(EVENT, "t=" + now + ",v1=" + signature)).isEqualTo(200);
    }

    @Test
    void whatCarriesNoSignatureCountsAsABadOne() throws Exception {
        assertThat(status(EVENT, null)).isEqualTo(400);
        assertThat(status("no json", BAD_SIGNATURE)).isEqualTo(400);
    }

    private int status(String payload, String signature) throws Exception {
        var request = post("/api/v1/stripe/webhook").contentType(MediaType.APPLICATION_JSON).content(payload);
        if (signature != null) request.header("Stripe-Signature", signature);
        return mockMvc.perform(request).andReturn().getResponse().getStatus();
    }
}
