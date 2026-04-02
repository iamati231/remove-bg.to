package io.removebackground.api.model;

import lombok.Data;

import java.time.Instant;
import java.util.List;

@Data
public class Job {

    private final String id;
    private final Instant createdAt = Instant.now();
    private final List<JobFile> files;
    /** "free" = compressed/resized, "pro" = original quality */
    private final String quality;
    /** Numeric priority: 0 = PRO (highest), 1 = STARTER, 2 = FREE, 3 = anonymous */
    private final int priority;
    /**
     * Email of the authenticated user who created this job, or {@code null}
     * for anonymous jobs. Used for ownership checks on delete.
     */
    private final String ownerEmail;

    public boolean isExpired(long ttlMinutes) {
        return createdAt.plusSeconds(ttlMinutes * 60).isBefore(Instant.now());
    }

    /** Returns true when {@code email} owns this job, or when the job is anonymous. */
    public boolean isOwnedBy(String email) {
        return ownerEmail == null || ownerEmail.equalsIgnoreCase(email);
    }
}
