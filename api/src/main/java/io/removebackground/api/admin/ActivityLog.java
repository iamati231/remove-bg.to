package io.removebackground.api.admin;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

/** Records for the panel. Writing one must never break the request it describes. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ActivityLog {

    private static final Duration KEPT = Duration.ofDays(180);

    private final ActivityEventRepository events;
    private final UsageDayRepository days;

    public void add(String type, String outcome, String userId, String actorId) {
        try {
            events.save(new ActivityEvent(type, outcome, userId, actorId));
        } catch (Exception e) {
            log.warn("Could not record {}: {}", type, e.getMessage());
        }
    }

    /** Source: "web", "guest" or "api". */
    public void countImages(String source, int images) {
        try {
            String day = LocalDate.now(ZoneOffset.UTC).toString();
            days.add(day + ":" + source, day, source, images);
        } catch (Exception e) {
            log.warn("Could not count images: {}", e.getMessage());
        }
    }

    List<ActivityEvent> recentEvents() {
        return events.findTop200ByOrderByAtDesc();
    }

    List<UsageDay> lastDays(int count) {
        return days.findByDayGreaterThanEqualOrderByDayDesc(
                LocalDate.now(ZoneOffset.UTC).minusDays(count - 1L).toString());
    }

    @Scheduled(fixedDelayString = "P1D")
    public void forgetOldEvents() {
        events.deleteByAtBefore(Instant.now().minus(KEPT));
    }
}
