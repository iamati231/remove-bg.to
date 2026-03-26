package io.removebackground.api.controller;

import com.stripe.Stripe;
import com.stripe.model.Customer;
import com.stripe.model.Subscription;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.checkout.SessionCreateParams;
import io.removebackground.api.model.User;
import io.removebackground.api.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/user")
@RequiredArgsConstructor
public class UserStripeController {

    private final UserService userService;

    @Value("${app.stripe.secret-key:}") private String stripeSecretKey;
    @Value("${app.stripe.starter-price-id:}") private String starterPriceId;
    @Value("${app.stripe.pro-price-id:}")     private String proPriceId;
    @Value("${app.stripe.success-url:https://remove-bg.to/?upgraded=true}") private String successUrl;
    @Value("${app.stripe.cancel-url:https://remove-bg.to/}") private String cancelUrl;

    @PostMapping("/checkout")
    public ResponseEntity<?> checkout(
            @RequestBody Map<String, String> body,
            Authentication auth) {

        if (stripeSecretKey == null || stripeSecretKey.isBlank()) {
            return ResponseEntity.status(503).body(Map.of("error", "Stripe not configured"));
        }

        String planKey = body.get("plan");
        String priceId = switch (planKey == null ? "" : planKey.toUpperCase()) {
            case "STARTER" -> starterPriceId;
            case "PRO"     -> proPriceId;
            default -> null;
        };
        if (priceId == null || priceId.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid plan"));
        }

        if (auth == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Login erforderlich"));
        }

        try {
            Stripe.apiKey = stripeSecretKey;
            User user = userService.findByEmail(auth.getName()).orElseThrow();

            // Create or reuse Stripe customer
            String customerId = user.getStripeCustomerId();
            if (customerId == null || customerId.isBlank()) {
                Customer customer = Customer.create(
                        CustomerCreateParams.builder()
                                .setEmail(user.getEmail())
                                .build());
                customerId = customer.getId();
                userService.setStripeCustomerId(user.getEmail(), customerId);
            }

            com.stripe.model.checkout.Session session = com.stripe.model.checkout.Session.create(
                    SessionCreateParams.builder()
                            .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
                            .setCustomer(customerId)
                            .addLineItem(SessionCreateParams.LineItem.builder()
                                    .setPrice(priceId)
                                    .setQuantity(1L)
                                    .build())
                            .setSuccessUrl(successUrl)
                            .setCancelUrl(cancelUrl)
                            .build());

            return ResponseEntity.ok(Map.of("url", session.getUrl()));
        } catch (Exception e) {
            log.error("User checkout error: {}", e.getMessage());
            return ResponseEntity.status(500).body(Map.of("error", "Checkout failed: " + e.getMessage()));
        }
    }

    @PostMapping("/cancel-subscription")
    public ResponseEntity<?> cancelSubscription(Authentication auth) {
        if (stripeSecretKey == null || stripeSecretKey.isBlank()) {
            return ResponseEntity.status(503).body(Map.of("error", "Stripe not configured"));
        }
        if (auth == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Login erforderlich"));
        }
        try {
            Stripe.apiKey = stripeSecretKey;
            User user = userService.findByEmail(auth.getName()).orElseThrow();
            String subId = user.getStripeSubscriptionId();
            if (subId == null || subId.isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "No active subscription found"));
            }
            Subscription sub = Subscription.retrieve(subId);
            sub.cancel();
            log.info("Subscription {} cancelled for user {}", subId, user.getEmail());
            return ResponseEntity.ok(Map.of("success", true));
        } catch (Exception e) {
            log.error("Cancel subscription error: {}", e.getMessage());
            return ResponseEntity.status(500).body(Map.of("error", "Cancellation failed: " + e.getMessage()));
        }
    }
}
