package io.removebackground.api.admin;

import java.time.Instant;

/**
 * Read-only projection of all admin-relevant data for a single user.
 * Aggregated from {@code User} and (optionally) {@code ApiKey}.
 */
public record AdminUserDto(

        // ── General ───────────────────────────────────────────────────────────
        String  id,
        String  email,
        String  firstName,
        String  lastName,
        Instant registeredAt,
        Instant lastLoginAt,

        // ── Account ───────────────────────────────────────────────────────────
        String  plan,            // FREE | STARTER | PRO
        boolean emailVerified,
        boolean admin,
        boolean locked,
        String  lockReason,
        Instant deletedAt,

        // ── Usage (current month) ─────────────────────────────────────────────
        int     monthlyUsageTotal,
        int     monthlyUsageApi,
        int     monthlyUsageUi,
        int     monthlyLimit,
        int     monthlyRemaining,

        // ── Payment ───────────────────────────────────────────────────────────
        String  stripeCustomerId,
        String  stripeSubscriptionId,   // null = no active subscription

        // ── API Key ───────────────────────────────────────────────────────────
        String  apiKeyToken,            // null = no key registered yet
        String  apiKeyPlan,
        Integer apiKeyMonthlyUsage,
        Integer apiKeyMonthlyLimit,
        Integer apiKeyRemaining,
        String  apiKeyResetMonth        // "YYYY-MM"
) {}
