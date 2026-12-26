package io.removebackground.api.admin;

import java.time.Instant;

/** Read-only projection of a User (+ their API key) for the admin panel. */
public record AdminUserDto(
        // General
        String id,
        String email,
        String firstName,
        String lastName,
        Instant registeredAt,
        Instant lastLoginAt,

        // Account
        String plan,
        boolean emailVerified,
        boolean admin,
        boolean locked,
        String lockReason,
        Instant deletedAt,

        // Usage
        int monthlyUsageTotal,
        int monthlyUsageApi,
        int monthlyUsageUi,
        int monthlyLimit,
        int monthlyRemaining,

        // Payment
        String stripeCustomerId,
        String stripeSubscriptionId,

        // API Key (nullable fields when no key exists). The token is masked: nobody but its owner needs it.
        String apiKeyToken,
        String apiKeyPlan,
        Integer apiKeyMonthlyUsage,
        Integer apiKeyMonthlyLimit,
        Integer apiKeyRemaining,
        String apiKeyResetMonth,

        Instant subscriptionCancelAt,
        // A subscription the API key holds on its own, apart from the account's.
        String apiKeySubscriptionId,
        // This month's free HD download; only FREE accounts can use it.
        boolean hdCreditAvailable
) {}
