package io.removebackground.api.controller;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.net.Webhook;
import io.removebackground.api.admin.ActivityLog;
import io.removebackground.api.model.User;
import io.removebackground.api.repository.UserRepository;
import io.removebackground.api.service.BillingService;
import io.removebackground.api.service.ClientIpService;
import io.removebackground.api.service.LoginAttemptService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/api/v1/stripe")
@RequiredArgsConstructor
public class StripeController {

    /** How old a signature may be: the library's own default. */
    private static final long SIGNATURE_TOLERANCE_SECONDS = 300;

    private final BillingService billingService;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final ActivityLog activityLog;
    private final LoginAttemptService loginAttemptService;
    private final ClientIpService clientIpService;

    @Value("${app.stripe.webhook-secret:}")
    private String webhookSecret;

    /** Receives Stripe webhooks. A failure answers 500, so that Stripe delivers the event again. */
    @PostMapping(value = "/webhook", consumes = "application/json")
    public ResponseEntity<String> webhook(
            @RequestBody String payload,
            @RequestHeader(value = "Stripe-Signature", required = false) String sigHeader,
            HttpServletRequest request) {

        if (webhookSecret.isBlank()) {
            // Not acknowledged, so that Stripe delivers the event again once the secret is set.
            log.warn("Stripe webhook received, but no webhook secret is configured");
            return ResponseEntity.status(503).body("not configured");
        }

        Event event;
        try {
            // Verified before parsing, so that whatever Stripe did not sign counts as a bad signature.
            Webhook.Signature.verifyHeader(payload, sigHeader == null ? "" : sigHeader, webhookSecret,
                    SIGNATURE_TOLERANCE_SECONDS);
            event = Webhook.constructEvent(payload, sigHeader, webhookSecret, SIGNATURE_TOLERANCE_SECONDS);
        } catch (SignatureVerificationException e) {
            // Only bad signatures are counted and refused: a signed event gets through whatever the count.
            String caller = "webhook:" + clientIpService.resolve(request);
            if (loginAttemptService.isBlocked(caller)) return ResponseEntity.status(429).body("too many requests");
            loginAttemptService.recordFailure(caller);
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
        String customerId = object.path("customer").stringValue(null);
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
            // Only the former key checkout set a client_reference_id; its open sessions still arrive here.
            case "checkout.session.completed" -> billingService.completeCheckout(
                    object.path("client_reference_id").stringValue(null),
                    object.path("customer").stringValue(null),
                    object.path("subscription").stringValue(null));
            case "customer.subscription.updated",
                 "customer.subscription.deleted",
                 "customer.subscription.pending_update_applied",
                 "customer.subscription.pending_update_expired" ->
                    billingService.sync(object.path("id").stringValue(null));
            default -> {
                return false;
            }
        }
        return true;
    }
}
