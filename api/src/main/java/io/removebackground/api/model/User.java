package io.removebackground.api.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.Instant;

@Entity
@Table(name = "users")
@Getter @Setter @NoArgsConstructor
public class User {

    public enum Plan {
        FREE, STARTER, PRO;

        public long maxFileSizeBytes() {
            return switch (this) {
                case PRO -> 50L * 1024 * 1024;
                case STARTER -> 15L * 1024 * 1024;
                default -> 5L * 1024 * 1024;
            };
        }

        public int maxFilesPerJob() {
            return switch (this) {
                case PRO -> 20;
                case STARTER -> 10;
                default -> 5;
            };
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Plan plan = Plan.FREE;

    private String stripeCustomerId;
    private String stripeSubscriptionId;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    private Instant hdCreditUsedAt;   // nullable — null = never used

    private boolean emailVerified = false;
    private String verificationToken;
    private Instant verificationTokenExpiry;

    private String resetPasswordToken;
    private Instant resetPasswordTokenExpiry;

    // Monthly image processing counter (resets each calendar month, UTC)
    private int monthlyImageCount = 0;
    private Instant monthlyImageResetAt;

    public boolean isHdCreditAvailable() {
        if (hdCreditUsedAt == null) return true;
        // Credit resets each calendar month (UTC)
        var usedMonth = java.time.YearMonth.from(
                java.time.ZonedDateTime.ofInstant(hdCreditUsedAt, java.time.ZoneOffset.UTC));
        var currentMonth = java.time.YearMonth.now(java.time.ZoneOffset.UTC);
        return usedMonth.isBefore(currentMonth);
    }

    public User(String email, String passwordHash) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.plan = Plan.FREE;
        this.createdAt = Instant.now();
    }

    /** Returns remaining images this month. FREE plan = 50/month; paid plans = Integer.MAX_VALUE */
    public int monthlyImagesRemaining() {
        if (plan != Plan.FREE) return Integer.MAX_VALUE;
        resetMonthlyCountIfNeeded();
        return Math.max(0, 50 - monthlyImageCount);
    }

    private void resetMonthlyCountIfNeeded() {
        var now = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC);
        if (monthlyImageResetAt == null) {
            monthlyImageResetAt = now.toInstant();
            monthlyImageCount = 0;
            return;
        }
        var resetAt = java.time.ZonedDateTime.ofInstant(monthlyImageResetAt, java.time.ZoneOffset.UTC);
        // Reset if different calendar month
        if (resetAt.getYear() != now.getYear() || resetAt.getMonthValue() != now.getMonthValue()) {
            monthlyImageCount = 0;
            monthlyImageResetAt = now.toInstant();
        }
    }

    public void incrementMonthlyImageCount(int count) {
        resetMonthlyCountIfNeeded();
        this.monthlyImageCount += count;
    }
}
