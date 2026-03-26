package io.removebackground.api.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class LoginAttemptService {

    private record AttemptRecord(int count, Instant windowStart) {}

    private static final int MAX_ATTEMPTS = 10;
    private static final int WINDOW_MINUTES = 15;

    private final ConcurrentHashMap<String, AttemptRecord> attempts = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper;
    private final Path storageFile;

    public LoginAttemptService(
            ObjectMapper objectMapper,
            @Value("${app.storage.path:/tmp/rembg-storage}") String storagePath
    ) {
        this.objectMapper = objectMapper;
        this.storageFile = Path.of(storagePath, "login-attempts.json");
    }

    @PostConstruct
    void load() {
        try {
            Files.createDirectories(storageFile.getParent());
            if (!Files.exists(storageFile)) {
                return;
            }
            Map<String, AttemptRecord> loaded = objectMapper.readValue(storageFile.toFile(), new TypeReference<>() {});
            attempts.clear();
            attempts.putAll(loaded);
            log.info("Loaded {} login-attempt records", attempts.size());
        } catch (Exception e) {
            log.warn("Could not load login-attempt state: {}", e.getMessage());
        }
    }

    public boolean isBlocked(String ip) {
        AttemptRecord record = attempts.get(ip);
        if (record == null) return false;
        Instant windowEnd = record.windowStart().plus(WINDOW_MINUTES, ChronoUnit.MINUTES);
        if (Instant.now().isAfter(windowEnd)) {
            attempts.remove(ip);
            persist();
            return false;
        }
        return record.count() >= MAX_ATTEMPTS;
    }

    public void recordFailure(String ip) {
        Instant now = Instant.now();
        attempts.merge(ip, new AttemptRecord(1, now), (existing, newVal) -> {
            Instant windowEnd = existing.windowStart().plus(WINDOW_MINUTES, ChronoUnit.MINUTES);
            if (now.isAfter(windowEnd)) {
                return new AttemptRecord(1, now);
            }
            return new AttemptRecord(existing.count() + 1, existing.windowStart());
        });
        persist();
    }

    public void clearAttempts(String ip) {
        attempts.remove(ip);
        persist();
    }

    @Scheduled(fixedDelay = 900000) // cleanup every 15 minutes
    public void cleanup() {
        Instant cutoff = Instant.now().minus(WINDOW_MINUTES, ChronoUnit.MINUTES);
        attempts.entrySet().removeIf(e -> e.getValue().windowStart().isBefore(cutoff));
        persist();
    }

    private synchronized void persist() {
        try {
            Path tmpFile = storageFile.resolveSibling(storageFile.getFileName() + ".tmp");
            objectMapper.writeValue(tmpFile.toFile(), new HashMap<>(attempts));
            Files.move(tmpFile, storageFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            log.warn("Could not persist login-attempt state: {}", e.getMessage());
        }
    }
}
