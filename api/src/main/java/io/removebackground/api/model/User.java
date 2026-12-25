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
                case PRO -> 10;
                case STARTER -> 5;
                default -> 1;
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
    /** Set while a cancelled subscription still runs: the moment it ends. */
    private Instant subscriptionCancelAt;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    private Instant hdCreditUsedAt;   // nullable — null = never used

    private boolean emailVerified = false;
    private String verificationToken;
    private Instant verificationTokenExpiry;

    private String resetPasswordToken;
    private Instant resetPasswordTokenExpiry;

    // Optional display name
    private String firstName;
    private String lastName;

    @Column(nullable = false, columnDefinition = "integer default 0")
    private boolean admin = false;

    private Instant lastLoginAt;

    /** Set on password reset/change — JWTs issued before this instant are rejected. Null = no restriction. */
    private Instant tokensValidAfter;

    @Column(nullable = false, columnDefinition = "integer default 0")
    private boolean locked = false;

    private String lockReason;

    /** Non-null = soft-deleted; the account is inactive. */
    private Instant deletedAt;

    // Monthly job counter — total (used for limit checks) and source breakdown
    @Column(nullable = false, columnDefinition = "integer default 0")
    private int monthlyImageCount = 0;
    @Column(nullable = false, columnDefinition = "integer default 0")
    private int monthlyApiJobCount = 0;
    @Column(nullable = false, columnDefinition = "integer default 0")
    private int monthlyUiJobCount  = 0;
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

    /** Monthly request limit per plan. */
    public int monthlyJobLimit() {
        return switch (plan) {
            case PRO     -> 5000;
            case STARTER -> 500;
            default      -> 50;
        };
    }

    /** Returns remaining requests this month (all plans). */
    public int monthlyImagesRemaining() {
        resetMonthlyCountIfNeeded();
        return Math.max(0, monthlyJobLimit() - monthlyImageCount);
    }

    private void resetMonthlyCountIfNeeded() {
        var now = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC);
        if (monthlyImageResetAt == null) {
            monthlyImageResetAt = now.toInstant();
            monthlyImageCount   = 0;
            monthlyApiJobCount  = 0;
            monthlyUiJobCount   = 0;
            return;
        }
        var resetAt = java.time.ZonedDateTime.ofInstant(monthlyImageResetAt, java.time.ZoneOffset.UTC);
        if (resetAt.getYear() != now.getYear() || resetAt.getMonthValue() != now.getMonthValue()) {
            monthlyImageCount   = 0;
            monthlyApiJobCount  = 0;
            monthlyUiJobCount   = 0;
            monthlyImageResetAt = now.toInstant();
        }
    }

    /** source: "API" or "UI" */
    public void incrementMonthlyImageCount(int count, String source) {
        resetMonthlyCountIfNeeded();
        this.monthlyImageCount += count;
        if ("API".equals(source)) this.monthlyApiJobCount += count;
        else                       this.monthlyUiJobCount  += count;
    }

    /** Backward-compatible overload — defaults to UI */
    public void incrementMonthlyImageCount(int count) {
        incrementMonthlyImageCount(count, "UI");
    }
}
