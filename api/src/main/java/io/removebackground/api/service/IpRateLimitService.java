package io.removebackground.api.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Service
public class IpRateLimitService {

    private record IpUsage(int count, int year, int month, int day) {}

    private final ConcurrentHashMap<String, IpUsage> usage = new ConcurrentHashMap<>();
    private static final int FREE_LIMIT = 5;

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
        log.info("IP rate limit counters cleared");
    }
}
