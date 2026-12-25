package io.removebackground.api.controller;

import com.stripe.model.Subscription;
import io.removebackground.api.model.User;
import io.removebackground.api.service.BillingService;
import io.removebackground.api.service.StripeGateway;
import io.removebackground.api.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** The account's own subscription: buy, change, cancel. */
@Slf4j
@RestController
@RequestMapping("/api/v1/user")
@RequiredArgsConstructor
public class UserStripeController {

    private final UserService userService;
    private final BillingService billingService;
    private final StripeGateway stripe;

    @Value("${app.stripe.secret-key:}") private String stripeSecretKey;
    @Value("${app.stripe.starter-price-id:}") private String starterPriceId;
    @Value("${app.stripe.pro-price-id:}")     private String proPriceId;
    @Value("${app.stripe.success-url:https://remove-bg.to/?upgraded=true}") private String successUrl;
    @Value("${app.stripe.cancel-url:https://remove-bg.to/}") private String cancelUrl;

    @PostMapping("/checkout")
    public ResponseEntity<?> checkout(@RequestBody Map<String, String> body, Authentication auth) {
        if (notConfigured()) return error(HttpStatus.SERVICE_UNAVAILABLE, "Stripe not configured");
        User.Plan plan = paidPlan(body.get("plan"));
        if (plan == null) return error(HttpStatus.BAD_REQUEST, "Invalid plan");
        if (auth == null) return error(HttpStatus.UNAUTHORIZED, "Login erforderlich");

        try {
            User user = userService.findByEmail(auth.getName()).orElseThrow();

            // One subscription per account: a running one is changed through /upgrade instead.
            Optional<Subscription> running = billingService.runningSubscription(user);
            if (running.isPresent()) {
                billingService.adopt(user, running.get());
                return error(HttpStatus.CONFLICT,
                        isUpgrade(plan, running.get(), user) ? "SUBSCRIPTION_EXISTS" : "ALREADY_SUBSCRIBED");
            }

            // Create or reuse Stripe customer
            String customerId = user.getStripeCustomerId();
            if (customerId == null || customerId.isBlank()) {
                customerId = stripe.createCustomer(user.getEmail());
                userService.setStripeCustomerId(user.getEmail(), customerId);
            }

            return ResponseEntity.ok(Map.of("url",
                    stripe.checkoutUrl(customerId, null, priceId(plan), successUrl, cancelUrl)));
        } catch (Exception e) {
            log.error("User checkout error", e);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "Checkout failed.");
        }
    }

    /** Moves the running subscription to a higher plan and charges the difference at once. */
    @PostMapping("/upgrade")
    public ResponseEntity<?> upgrade(@RequestBody Map<String, String> body, Authentication auth) {
        if (notConfigured()) return error(HttpStatus.SERVICE_UNAVAILABLE, "Stripe not configured");
        User.Plan plan = paidPlan(body.get("plan"));
        if (plan == null) return error(HttpStatus.BAD_REQUEST, "Invalid plan");
        if (auth == null) return error(HttpStatus.UNAUTHORIZED, "Login erforderlich");

        try {
            User user = userService.findByEmail(auth.getName()).orElseThrow();
            Optional<Subscription> running = billingService.runningSubscription(user);
            if (running.isEmpty()) return error(HttpStatus.CONFLICT, "NO_SUBSCRIPTION");
            boolean stored = billingService.adopt(user, running.get());
            if (!isUpgrade(plan, running.get(), user)) return error(HttpStatus.CONFLICT, "ALREADY_SUBSCRIBED");
            // Unused time of an overdue subscription would be credited although it was never paid.
            if (!Set.of("active", "trialing").contains(running.get().getStatus())) {
                return error(HttpStatus.CONFLICT, "PAYMENT_OPEN");
            }
            // The key pays for a subscription of its own: this change could not be stored without losing that one.
            if (!stored) return error(HttpStatus.CONFLICT, "KEY_SUBSCRIPTION");

            Subscription updated = billingService.upgrade(user, running.get(), priceId(plan));
            if (updated.getPendingUpdate() != null) {
                // The card was declined or needs a confirmation: the customer pays on Stripe's page.
                return ResponseEntity.ok(Map.of("paymentUrl", updated.getLatestInvoiceObject().getHostedInvoiceUrl()));
            }
            return ResponseEntity.ok(Map.of("plan", plan.name()));
        } catch (Exception e) {
            log.error("Upgrade error", e);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "Upgrade failed.");
        }
    }

    /** Cancels at the end of the paid period, as the terms promise. */
    @PostMapping("/cancel-subscription")
    public ResponseEntity<?> cancelSubscription(Authentication auth) {
        if (notConfigured()) return error(HttpStatus.SERVICE_UNAVAILABLE, "Stripe not configured");
        if (auth == null) return error(HttpStatus.UNAUTHORIZED, "Login erforderlich");
        try {
            User user = userService.findByEmail(auth.getName()).orElseThrow();
            if (!billingService.cancelAtPeriodEnd(user)) {
                return error(HttpStatus.BAD_REQUEST, "No active subscription found");
            }
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            log.error("Cancel subscription error", e);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "Cancellation failed.");
        }
    }

    @PostMapping("/resume-subscription")
    public ResponseEntity<?> resumeSubscription(Authentication auth) {
        if (notConfigured()) return error(HttpStatus.SERVICE_UNAVAILABLE, "Stripe not configured");
        if (auth == null) return error(HttpStatus.UNAUTHORIZED, "Login erforderlich");
        try {
            User user = userService.findByEmail(auth.getName()).orElseThrow();
            if (!billingService.resume(user)) return error(HttpStatus.CONFLICT, "NO_SUBSCRIPTION");
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            log.error("Resume subscription error", e);
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "Resume failed.");
        }
    }

    private boolean notConfigured() {
        return stripeSecretKey == null || stripeSecretKey.isBlank();
    }

    private User.Plan paidPlan(String name) {
        User.Plan plan = switch (name == null ? "" : name.toUpperCase()) {
            case "STARTER" -> User.Plan.STARTER;
            case "PRO"     -> User.Plan.PRO;
            default -> null;
        };
        return plan == null || priceId(plan).isBlank() ? null : plan;
    }

    private String priceId(User.Plan plan) {
        return plan == User.Plan.PRO ? proPriceId : starterPriceId;
    }

    private boolean isUpgrade(User.Plan target, Subscription running, User user) {
        // A price from before a price change is unknown; then the stored plan counts.
        return target.compareTo(billingService.planOf(running).orElse(user.getPlan())) > 0;
    }

    private static ResponseEntity<Map<String, String>> error(HttpStatus status, String code) {
        return ResponseEntity.status(status).body(Map.of("error", code));
    }
}
