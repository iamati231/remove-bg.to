package io.removebackground.api.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.YearMonth;

@Entity
@Table(name = "api_keys")
@Getter
@Setter
@NoArgsConstructor
public class ApiKey {

    public enum Plan {
        FREE(50), STARTER(500), PRO(5000);

        public final int monthlyLimit;
        Plan(int limit) { this.monthlyLimit = limit; }
    }

    @Id
    @Column(name = "api_key", nullable = false, unique = true)
    private String key;

    @Column(nullable = false, unique = true)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Plan plan = Plan.FREE;

    @Column(nullable = false)
    private int monthlyUsage = 0;

    @Column(nullable = false)
    private String resetMonth = YearMonth.now().toString();

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    private String stripeSubscriptionId;

    public ApiKey(String key, String email) {
        this.key = key;
        this.email = email;
        this.plan = Plan.FREE;
        this.monthlyUsage = 0;
        this.resetMonth = YearMonth.now().toString();
        this.createdAt = Instant.now();
    }

    /** Resets usage counter if we're in a new month. */
    public void resetIfNewMonth() {
        String current = YearMonth.now().toString();
        if (!current.equals(resetMonth)) {
            monthlyUsage = 0;
            resetMonth = current;
        }
    }

    public boolean isWithinLimit() {
        resetIfNewMonth();
        return monthlyUsage < plan.monthlyLimit;
    }

    public int getRemainingRequests() {
        resetIfNewMonth();
        return Math.max(0, plan.monthlyLimit - monthlyUsage);
    }
}
