package io.removebackground.api.admin;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** One admin action or Stripe event. Accounts appear by ID only: no address, no IP, no file name. */
@Entity
@Table(name = "activity_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ActivityEvent {

    @Id
    private String id;

    @Column(name = "event_at", nullable = false)
    private Instant at;

    @Column(name = "event_type", nullable = false)
    private String type;

    @Column(nullable = false)
    private String outcome;

    private String userId;
    private String actorId;

    ActivityEvent(String type, String outcome, String userId, String actorId) {
        this.id = UUID.randomUUID().toString();
        this.at = Instant.now();
        this.type = type;
        this.outcome = outcome;
        this.userId = userId;
        this.actorId = actorId;
    }
}
