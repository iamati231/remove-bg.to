package io.removebackground.api.service;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.nio.file.Files;
import java.nio.file.Path;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkerClient {

    private final RestTemplate restTemplate;

    @Value("${app.worker.url}")
    private String workerUrl;

    @Value("${app.worker.secret:}")
    private String workerSecret;

    @PostConstruct
    public void checkWorkerSecret() {
        if (workerSecret == null || workerSecret.isBlank()) {
            log.warn("app.worker.secret is not configured — the worker endpoint is unprotected. " +
                     "Set WORKER_SECRET in production to prevent unauthorized direct access.");
        }
    }

    /**
     * Sends an image file to the rembg worker and returns the processed bytes.
     *
     * <p>Wrapped with a Resilience4j circuit breaker named {@code worker}.
     * Configuration (thresholds, wait duration, etc.) is set in {@code application.yml}.
     * When the circuit is open, callers receive a {@link RuntimeException} immediately
     * instead of waiting for connection timeouts to pile up.
     *
     * @param outputFormat desired output format: "png" (default), "jpeg", or "webp"
     */
    @CircuitBreaker(name = "worker")
    public byte[] processImage(Path inputPath, String filename, String quality, String outputFormat) throws Exception {
        byte[] imageBytes = Files.readAllBytes(inputPath);

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        ByteArrayResource resource = new ByteArrayResource(imageBytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
        body.add("file", resource);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        if (workerSecret != null && !workerSecret.isBlank()) {
            headers.set("X-Worker-Secret", workerSecret);
        }

        HttpEntity<MultiValueMap<String, Object>> requestEntity = new HttpEntity<>(body, headers);

        String q = (quality != null && !quality.isBlank()) ? quality : "free";
        String fmt = (outputFormat != null && !outputFormat.isBlank()) ? outputFormat : "png";
        log.debug("Sending {} ({} bytes) to worker [quality={}, format={}]", filename, imageBytes.length, q, fmt);

        ResponseEntity<byte[]> response = restTemplate.exchange(
                workerUrl + "/process?quality=" + q + "&output_format=" + fmt,
                HttpMethod.POST,
                requestEntity,
                byte[].class
        );

        if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
            throw new RuntimeException("Worker returned non-2xx: " + response.getStatusCode());
        }

        log.debug("Worker returned {} bytes for {}", response.getBody().length, filename);
        return response.getBody();
    }

    /** Convenience overload — defaults to PNG output (used by v1 job pipeline). */
    public byte[] processImage(Path inputPath, String filename, String quality) throws Exception {
        return processImage(inputPath, filename, quality, "png");
    }
}
