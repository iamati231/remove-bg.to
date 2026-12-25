package io.removebackground.api.admin;

import io.removebackground.api.repository.UserRepository;
import io.removebackground.api.service.ClientIpService;
import io.removebackground.api.service.EmailService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.RedisConnectionCommands;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * How the running system is doing. Settings are reported as set or not set, never with their value.
 * The one exception is the list of trusted proxies: no secret, and needed to judge the detected address.
 */
@Slf4j
@Service
public class AdminSystemService {

    private final RestTemplate restTemplate;
    private final StringRedisTemplate redis;
    private final UserRepository userRepository;
    private final EmailService emailService;
    private final ClientIpService clientIpService;
    private final ThreadPoolExecutor jobExecutor;
    private final Environment env;

    public AdminSystemService(RestTemplateBuilder builder, StringRedisTemplate redis, UserRepository userRepository,
                              EmailService emailService, ClientIpService clientIpService,
                              @Qualifier("jobExecutor") ThreadPoolExecutor jobExecutor, Environment env) {
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(3))
                .setReadTimeout(Duration.ofSeconds(3))
                .build();
        this.redis = redis;
        this.userRepository = userRepository;
        this.emailService = emailService;
        this.clientIpService = clientIpService;
        this.jobExecutor = jobExecutor;
        this.env = env;
    }

    public Map<String, Object> status(HttpServletRequest request) {
        Map<String, Object> components = new LinkedHashMap<>();
        components.put("worker", upOrDown(this::workerAnswers));
        components.put("redis", upOrDown(this::redisAnswers));
        components.put("database", upOrDown(() -> userRepository.count() >= 0));
        components.put("mail", emailService.isEnabled() ? "up" : "off");

        Map<String, Object> queue = new LinkedHashMap<>();
        queue.put("running", jobExecutor.getActiveCount());
        queue.put("waiting", jobExecutor.getQueue().size());
        queue.put("threads", jobExecutor.getCorePoolSize());

        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("stripeSecretKey", isSet("app.stripe.secret-key"));
        settings.put("stripeWebhookSecret", isSet("app.stripe.webhook-secret"));
        settings.put("stripeStarterPrice", isSet("app.stripe.starter-price-id"));
        settings.put("stripeProPrice", isSet("app.stripe.pro-price-id"));
        settings.put("workerSecret", isSet("app.worker.secret"));
        settings.put("sentry", isSet("sentry.dsn"));
        settings.put("secureCookie", isOn("app.jwt.cookie-secure"));
        settings.put("emailVerification", isOn("app.email-verification.enabled"));
        settings.put("swagger", isOn("app.security.swagger-enabled"));

        Map<String, Object> status = new LinkedHashMap<>();
        status.put("components", components);
        status.put("storage", storage());
        status.put("queue", queue);
        status.put("settings", settings);
        // Shows whether APP_TRUSTED_PROXIES fits: "yourIp" must be your own address, not the proxy's.
        status.put("trustedProxies", env.getProperty("app.security.trusted-proxies", ""));
        status.put("yourIp", clientIpService.resolve(request));
        status.put("directIp", request.getRemoteAddr());
        return status;
    }

    private Map<String, Object> storage() {
        Map<String, Object> storage = new LinkedHashMap<>();
        try {
            Path path = Path.of(env.getProperty("app.storage.path", "/tmp/rembg-storage"));
            FileStore store = Files.getFileStore(path);
            storage.put("freeBytes", store.getUsableSpace());
            storage.put("totalBytes", store.getTotalSpace());
        } catch (IOException e) {
            log.warn("Storage cannot be read: {}", e.getMessage());
        }
        return storage;
    }

    private boolean workerAnswers() {
        return restTemplate.getForEntity(env.getProperty("app.worker.url") + "/health", String.class)
                .getStatusCode().is2xxSuccessful();
    }

    private boolean redisAnswers() {
        return redis.execute((RedisCallback<String>) RedisConnectionCommands::ping) != null;
    }

    private static String upOrDown(java.util.function.BooleanSupplier check) {
        try {
            return check.getAsBoolean() ? "up" : "down";
        } catch (Exception e) {
            return "down";
        }
    }

    private boolean isSet(String property) {
        return !env.getProperty(property, "").isBlank();
    }

    private boolean isOn(String property) {
        return env.getProperty(property, Boolean.class, false);
    }
}
