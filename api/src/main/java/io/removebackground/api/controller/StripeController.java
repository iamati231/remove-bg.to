package io.removebackground.api.controller;

import com.stripe.Stripe;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.model.Subscription;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import com.stripe.param.checkout.SessionCreateParams;
import io.removebackground.api.model.ApiKey;
import io.removebackground.api.model.User;
import io.removebackground.api.service.ApiKeyService;
import io.removebackground.api.service.UserService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/stripe")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class StripeController {

    private final ApiKeyService apiKeyService;
    private final UserService userService;

    @Value("${app.stripe.secret-key:}")
    private String secretKey;

    @Value("${app.stripe.webhook-secret:}")
    private String webhookSecret;

    @Value("${app.stripe.starter-price-id:}")
    private String starterPriceId;

    @Value("${app.stripe.pro-price-id:}")
    private String proPriceId;

    @Value("${app.stripe.success-url:https://remove-bg.to/api?upgraded=true}")
    private String successUrl;

    @Value("${app.stripe.cancel-url:https://remove-bg.to/api}")
    private String cancelUrl;

    @PostConstruct
    void init() {
        if (!secretKey.isBlank()) Stripe.apiKey = secretKey;
    }

    /** Creates a Stripe Checkout session for upgrading an existing API key. */
    @PostMapping("/checkout")
    public ResponseEntity<?> createCheckout(@RequestBody Map<String, String> body) {
        if (secretKey.isBlank()) {
            return ResponseEntity.status(503).body(Map.of("error", "Stripe not configured."));
        }
        String plan   = body.getOrDefault("plan", "").toUpperCase();
        String apiKey = body.getOrDefault("apiKey", "");

        String priceId = switch (plan) {
            case "STARTER" -> starterPriceId;
            case "PRO"     -> proPriceId;
            default        -> "";
        };
        if (priceId.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Ungültiger Plan."));
        }
        if (apiKeyService.findByToken(apiKey).isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "API-Key nicht gefunden."));
        }

        try {
            Session session = Session.create(
                    SessionCreateParams.builder()
                            .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
                            .addLineItem(SessionCreateParams.LineItem.builder()
                                    .setPrice(priceId)
                                    .setQuantity(1L)
                                    .build())
                            .setClientReferenceId(apiKey)
                            .setSuccessUrl(successUrl)
                            .setCancelUrl(cancelUrl)
                            .build()
            );
            return ResponseEntity.ok(Map.of("url", session.getUrl()));
        } catch (Exception e) {
            log.error("Stripe checkout error: {}", e.getMessage());
            return ResponseEntity.status(500).body(Map.of("error", "Stripe-Fehler: " + e.getMessage()));
        }
    }

    /** Receives Stripe webhooks and upgrades the API key after successful payment. */
    @PostMapping(value = "/webhook", consumes = "application/json")
    public ResponseEntity<String> webhook(
            @RequestBody String payload,
            @RequestHeader(value = "Stripe-Signature", required = false) String sigHeader) {

        if (webhookSecret.isBlank()) return ResponseEntity.ok("skipped");

        Event event;
        try {
            event = Webhook.constructEvent(payload, sigHeader, webhookSecret);
        } catch (SignatureVerificationException e) {
            log.warn("Stripe webhook signature invalid");
            return ResponseEntity.badRequest().body("invalid signature");
        }

        if ("checkout.session.completed".equals(event.getType())) {
            Session session = (Session) event.getDataObjectDeserializer()
                    .getObject().orElse(null);
            if (session != null) {
                String apiKeyToken = session.getClientReferenceId();
                String subId       = session.getSubscription();
                if (apiKeyToken != null && !apiKeyToken.isBlank()) {
                    // API key upgrade flow
                    ApiKey.Plan newPlan = resolveplan(session, subId);
                    if (newPlan != null) {
                        apiKeyService.upgradePlan(apiKeyToken, newPlan, subId);
                        log.info("Upgraded key {} to {} via Stripe", apiKeyToken, newPlan);
                    }
                } else {
                    // User subscription flow (no clientReferenceId)
                    String customerId = session.getCustomer();
                    if (customerId != null && subId != null) {
                        User.Plan userPlan = resolveUserPlan(subId);
                        if (userPlan != null) {
                            userService.upgradePlan(customerId, subId, userPlan);
                            log.info("Upgraded user with customer {} to {} via Stripe", customerId, userPlan);
                        }
                    }
                }
            }
        } else if ("customer.subscription.deleted".equals(event.getType())) {
            Subscription sub = (Subscription) event.getDataObjectDeserializer()
                    .getObject().orElse(null);
            if (sub != null) {
                // Try API key first
                var apiKey = apiKeyService.findBySubscriptionId(sub.getId());
                if (apiKey.isPresent()) {
                    apiKeyService.upgradePlan(apiKey.get().getKey(), ApiKey.Plan.FREE, null);
                } else {
                    // Try user subscription
                    userService.downgradePlan(sub.getId());
                }
            }
        }

        return ResponseEntity.ok("ok");
    }

    private ApiKey.Plan resolveplan(Session session, String subId) {
        if (subId == null) return null;
        try {
            Subscription sub = Subscription.retrieve(subId);
            String priceId = sub.getItems().getData().get(0).getPrice().getId();
            if (priceId.equals(starterPriceId)) return ApiKey.Plan.STARTER;
            if (priceId.equals(proPriceId))     return ApiKey.Plan.PRO;
        } catch (Exception e) {
            log.warn("Could not resolve plan: {}", e.getMessage());
        }
        return null;
    }

    private User.Plan resolveUserPlan(String subId) {
        if (subId == null) return null;
        try {
            Subscription sub = Subscription.retrieve(subId);
            String priceId = sub.getItems().getData().get(0).getPrice().getId();
            if (priceId.equals(starterPriceId)) return User.Plan.STARTER;
            if (priceId.equals(proPriceId))     return User.Plan.PRO;
        } catch (Exception e) {
            log.warn("Could not resolve user plan: {}", e.getMessage());
        }
        return null;
    }
}
