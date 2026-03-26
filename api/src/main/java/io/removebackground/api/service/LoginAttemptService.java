package io.removebackground.api.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class LoginAttemptService {

    private record AttemptRecord(int count, Instant windowStart) {}

    private static final int MAX_ATTEMPTS = 10;
    private static final int WINDOW_MINUTES = 15;

    private final ConcurrentHashMap<String, AttemptRecord> attempts = new ConcurrentHashMap<>();

    public boolean isBlocked(String ip) {
        AttemptRecord record = attempts.get(ip);
        if (record == null) return false;
        Instant windowEnd = record.windowStart().plus(WINDOW_MINUTES, ChronoUnit.MINUTES);
        if (Instant.now().isAfter(windowEnd)) {
            attempts.remove(ip);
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
    }

    public void clearAttempts(String ip) {
        attempts.remove(ip);
    }

    @Scheduled(fixedDelay = 900000) // cleanup every 15 minutes
    public void cleanup() {
        Instant cutoff = Instant.now().minus(WINDOW_MINUTES, ChronoUnit.MINUTES);
        attempts.entrySet().removeIf(e -> e.getValue().windowStart().isBefore(cutoff));
    }
}
