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
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class IpRateLimitService {

    private record IpUsage(int count, int year, int month, int day) {}

    private final ConcurrentHashMap<String, IpUsage> usage = new ConcurrentHashMap<>();
    private static final int FREE_LIMIT = 5;

    private final ObjectMapper objectMapper;
    private final Path storageFile;

    public IpRateLimitService(
            ObjectMapper objectMapper,
            @Value("${app.storage.path:/tmp/rembg-storage}") String storagePath
    ) {
        this.objectMapper = objectMapper;
        this.storageFile = Path.of(storagePath, "ip-rate-limit.json");
    }

    @PostConstruct
    void load() {
        try {
            Files.createDirectories(storageFile.getParent());
            if (!Files.exists(storageFile)) {
                return;
            }
            Map<String, IpUsage> loaded = objectMapper.readValue(storageFile.toFile(), new TypeReference<>() {});
            usage.clear();
            usage.putAll(loaded);
            log.info("Loaded {} IP rate-limit records", usage.size());
        } catch (Exception e) {
            log.warn("Could not load IP rate-limit state: {}", e.getMessage());
        }
    }

    public boolean isLimitReached(String ip) {
        IpUsage u = usage.get(ip);
        if (u == null) return false;
        var now = ZonedDateTime.now(ZoneOffset.UTC);
        if (u.year() != now.getYear() || u.month() != now.getMonthValue() || u.day() != now.getDayOfMonth()) return false;
        return u.count() >= FREE_LIMIT;
    }

    public void increment(String ip, int count) {
        var now = ZonedDateTime.now(ZoneOffset.UTC);
        usage.merge(ip, new IpUsage(count, now.getYear(), now.getMonthValue(), now.getDayOfMonth()), (existing, newVal) -> {
            if (existing.year() != now.getYear() || existing.month() != now.getMonthValue() || existing.day() != now.getDayOfMonth()) {
                return new IpUsage(count, now.getYear(), now.getMonthValue(), now.getDayOfMonth());
            }
            return new IpUsage(existing.count() + count, now.getYear(), now.getMonthValue(), now.getDayOfMonth());
        });
        persist();
    }

    public int remaining(String ip) {
        IpUsage u = usage.get(ip);
        var now = ZonedDateTime.now(ZoneOffset.UTC);
        if (u == null || u.year() != now.getYear() || u.month() != now.getMonthValue() || u.day() != now.getDayOfMonth()) return FREE_LIMIT;
        return Math.max(0, FREE_LIMIT - u.count());
    }

    @Scheduled(cron = "0 0 0 * * *") // midnight every day
    public void cleanup() {
        usage.clear();
        persist();
        log.info("IP rate limit counters cleared");
    }

    private synchronized void persist() {
        try {
            Path tmpFile = storageFile.resolveSibling(storageFile.getFileName() + ".tmp");
            objectMapper.writeValue(tmpFile.toFile(), new HashMap<>(usage));
            Files.move(tmpFile, storageFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            log.warn("Could not persist IP rate-limit state: {}", e.getMessage());
        }
    }
}
