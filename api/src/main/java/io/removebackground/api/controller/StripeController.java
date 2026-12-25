package io.removebackground.api.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.net.Webhook;
import io.removebackground.api.admin.ActivityLog;
import io.removebackground.api.model.ApiKey;
import io.removebackground.api.model.User;
import io.removebackground.api.repository.UserRepository;
import io.removebackground.api.service.ApiKeyService;
import io.removebackground.api.service.BillingService;
import io.removebackground.api.service.StripeGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/stripe")
@RequiredArgsConstructor
public class StripeController {

    private final ApiKeyService apiKeyService;
    private final BillingService billingService;
    private final StripeGateway stripe;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final ActivityLog activityLog;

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
        ApiKey key = apiKeyService.findByToken(apiKey).orElse(null);
        if (key == null) {
            return ResponseEntity.badRequest().body(Map.of("error", "API-Key nicht gefunden."));
        }
        if (apiKeyService.isAccountDisabled(key)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "ACCOUNT_DISABLED"));
        }
        boolean subscribed = key.getStripeSubscriptionId() != null
                || userRepository.findByEmailIgnoreCase(key.getEmail())
                        .map(User::getStripeSubscriptionId).isPresent();
        if (subscribed) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "SUBSCRIPTION_EXISTS"));
        }

        try {
            return ResponseEntity.ok(Map.of("url",
                    stripe.checkoutUrl(null, apiKey, priceId, successUrl, cancelUrl)));
        } catch (Exception e) {
            log.error("Stripe checkout error", e);
            return ResponseEntity.status(500).body(Map.of("error", "Stripe error."));
        }
    }

    /** Receives Stripe webhooks. A failure answers 500, so that Stripe delivers the event again. */
    @PostMapping(value = "/webhook", consumes = "application/json")
    public ResponseEntity<String> webhook(
            @RequestBody String payload,
            @RequestHeader(value = "Stripe-Signature", required = false) String sigHeader) {

        if (webhookSecret.isBlank()) {
            // Not acknowledged, so that Stripe delivers the event again once the secret is set.
            log.warn("Stripe webhook received, but no webhook secret is configured");
            return ResponseEntity.status(503).body("not configured");
        }

        Event event;
        try {
            event = Webhook.constructEvent(payload, sigHeader, webhookSecret);
        } catch (SignatureVerificationException e) {
            log.warn("Stripe webhook signature invalid");
            return ResponseEntity.badRequest().body("invalid signature");
        }

        String userId = null;
        try {
            // Only IDs are read from the event, whatever API version the endpoint sends it in;
            // the state itself is read from Stripe, so a late or repeated event cannot roll it back.
            JsonNode object = objectMapper.readTree(event.getDataObjectDeserializer().getRawJson());
            userId = accountOf(object);
            if (handle(event.getType(), object)) activityLog.add(event.getType(), "ok", userId, null);
        } catch (Exception e) {
            log.error("Stripe webhook {} ({}) failed", event.getType(), event.getId(), e);
            activityLog.add(event.getType(), "error", userId, null);
            return ResponseEntity.status(500).body("error");
        }
        return ResponseEntity.ok("ok");
    }

    /** The account of the event's customer, for the record only: a failed lookup must not stop the event. */
    private String accountOf(JsonNode object) {
        String customerId = object.path("customer").textValue();
        if (customerId == null) return null;
        try {
            return userRepository.findByStripeCustomerId(customerId).map(User::getId).orElse(null);
        } catch (RuntimeException e) {
            log.warn("No account for the record of customer {}", customerId, e);
            return null;
        }
    }

    /** Returns false for an event this application does not act on. */
    private boolean handle(String type, JsonNode object) throws StripeException {
        switch (type) {
            case "checkout.session.completed" -> billingService.completeCheckout(
                    object.path("client_reference_id").textValue(),
                    object.path("customer").textValue(),
                    object.path("subscription").textValue());
            case "customer.subscription.updated",
                 "customer.subscription.deleted",
                 "customer.subscription.pending_update_applied",
                 "customer.subscription.pending_update_expired" ->
                    billingService.sync(object.path("id").textValue());
            default -> {
                return false;
            }
        }
        return true;
    }
}
