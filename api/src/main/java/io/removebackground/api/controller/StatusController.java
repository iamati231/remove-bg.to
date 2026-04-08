package io.removebackground.api.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/status")
public class StatusController {

    @Value("${app.worker.url}")
    private String workerUrl;

    private final RestTemplate restTemplate;

    public StatusController(RestTemplateBuilder builder) {
        this.restTemplate = builder
                .setConnectTimeout(Duration.ofSeconds(3))
                .setReadTimeout(Duration.ofSeconds(3))
                .build();
    }

    @GetMapping
    public ResponseEntity<Map<String, Object>> getStatus() {
        boolean workerUp = checkWorker();
        String overall = workerUp ? "ok" : "degraded";

        Map<String, Object> components = new LinkedHashMap<>();
        components.put("api", "up");
        components.put("worker", workerUp ? "up" : "down");

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", overall);
        response.put("components", components);
        response.put("timestamp", Instant.now().toString());

        return ResponseEntity.ok(response);
    }

    private boolean checkWorker() {
        try {
            ResponseEntity<String> resp = restTemplate.getForEntity(workerUrl + "/health", String.class);
            return resp.getStatusCode().is2xxSuccessful();
        } catch (Exception e) {
            log.debug("Worker health check failed: {}", e.getMessage());
            return false;
        }
    }
}
