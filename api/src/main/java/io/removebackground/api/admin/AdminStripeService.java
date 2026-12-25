package io.removebackground.api.admin;

import com.stripe.exception.StripeException;
import com.stripe.model.Subscription;
import io.removebackground.api.model.ApiKey;
import io.removebackground.api.model.User;
import io.removebackground.api.repository.ApiKeyRepository;
import io.removebackground.api.repository.UserRepository;
import io.removebackground.api.service.ApiKeyService;
import io.removebackground.api.service.BillingService;
import io.removebackground.api.service.StripeGateway;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** What the panel asks Stripe: only on demand, one account or one comparison at a time. */
@Service
@RequiredArgsConstructor
public class AdminStripeService {

    public record SubscriptionView(String id, String status, String plan, boolean stored,
                                   Instant currentPeriodEnd, boolean cancelAtPeriodEnd, String url) {
    }

    public record StripeView(String customerId, String storedSubscriptionId, List<SubscriptionView> subscriptions) {
    }

    private final StripeGateway stripe;
    private final BillingService billing;
    private final UserRepository userRepository;
    private final ApiKeyRepository apiKeyRepository;

    @Value("${app.stripe.secret-key:}")
    private String secretKey;

    /** The subscription bought for the API key alone, if there is one. */
    static String ownSubscription(User user, ApiKey key) {
        String id = key == null ? null : key.getStripeSubscriptionId();
        return id == null || id.equals(user.getStripeSubscriptionId()) ? null : id;
    }

    public StripeView view(User user) throws StripeException {
        String dashboard = "https://dashboard.stripe.com/" + (secretKey.contains("_test_") ? "test/" : "");
        List<SubscriptionView> views = all(user).values().stream()
                .map(s -> new SubscriptionView(s.getId(), s.getStatus(),
                        billing.planOf(s).map(Enum::name).orElse(null),
                        s.getId().equals(user.getStripeSubscriptionId()),
                        s.getCurrentPeriodEnd() == null ? null : Instant.ofEpochSecond(s.getCurrentPeriodEnd()),
                        Boolean.TRUE.equals(s.getCancelAtPeriodEnd()),
                        dashboard + "subscriptions/" + s.getId()))
                .toList();
        return new StripeView(user.getStripeCustomerId(), user.getStripeSubscriptionId(), views);
    }

    /** Takes over what Stripe bills right now. */
    void apply(User user) throws StripeException {
        // This sets the key too, so a subscription the key holds alone would be lost from sight.
        if (billsTheKeyAlone(user)) {
            throw new Refused(HttpStatus.CONFLICT, "KEY_SUBSCRIPTION");
        }
        if (!billing.reconcile(user)) throw new Refused(HttpStatus.CONFLICT, "UNKNOWN_PRICE");
    }

    /** Whether Stripe runs a subscription that only the API key knows. */
    boolean billsTheKeyAlone(User user) throws StripeException {
        return ofKeyAlone(user).filter(BillingService::isRunning).isPresent();
    }

    /** Lets every subscription of the account and of its key end with the paid period. */
    void cancelAtPeriodEnd(User user) throws StripeException {
        if (!knownToStripe(user)) return;
        // Read first: storing the account's cancellation copies its subscription ID onto the key.
        Optional<Subscription> alone = ofKeyAlone(user).filter(BillingService::isRunning);
        billing.cancelAtPeriodEnd(user);
        // A subscription bought for the API key alone is not on the account.
        if (alone.isPresent() && !Boolean.TRUE.equals(alone.get().getCancelAtPeriodEnd())) {
            stripe.setCancelAtPeriodEnd(alone.get(), true);
        }
    }

    /** Ends every subscription of the account and of its key at once. */
    void cancelNow(User user) throws StripeException {
        if (!knownToStripe(user)) return;
        for (Subscription subscription : all(user).values()) {
            if (!BillingService.hasEnded(subscription)) stripe.cancelNow(subscription);
        }
    }

    private Map<String, Subscription> all(User user) throws StripeException {
        Map<String, Subscription> all = new LinkedHashMap<>(billing.subscriptionsOf(user));
        ofKeyAlone(user).ifPresent(s -> all.putIfAbsent(s.getId(), s));
        return all;
    }

    private Optional<Subscription> ofKeyAlone(User user) throws StripeException {
        return billing.retrieveIfKnown(ownSubscription(user, keyOf(user).orElse(null)));
    }

    private boolean knownToStripe(User user) {
        return user.getStripeCustomerId() != null || user.getStripeSubscriptionId() != null
                || keyOf(user).map(ApiKey::getStripeSubscriptionId).isPresent();
    }

    private Optional<ApiKey> keyOf(User user) {
        return apiKeyRepository.findByEmailIgnoreCase(user.getEmail());
    }

    /** Holds everything Stripe bills against everything the database grants. */
    public List<Finding> compare() throws StripeException {
        List<Subscription> all = stripe.listAll();
        List<User> users = userRepository.findAll();

        Map<String, User> bySubscription = new LinkedHashMap<>();
        Map<String, User> byCustomer = new LinkedHashMap<>();
        Map<String, User> byEmail = new LinkedHashMap<>();
        for (User user : users) {
            if (user.getStripeSubscriptionId() != null) bySubscription.put(user.getStripeSubscriptionId(), user);
            if (user.getStripeCustomerId() != null) byCustomer.put(user.getStripeCustomerId(), user);
            byEmail.put(user.getEmail().toLowerCase(), user);
        }
        // Subscriptions that a key holds alone: they grant the key's plan, not the account's.
        Map<String, ApiKey> alone = new HashMap<>();
        for (ApiKey key : apiKeyRepository.findAll()) {
            User owner = byEmail.get(key.getEmail().toLowerCase());
            if (owner != null && ownSubscription(owner, key) != null) {
                alone.put(key.getStripeSubscriptionId(), key);
                bySubscription.putIfAbsent(key.getStripeSubscriptionId(), owner);
            }
        }

        List<Finding> found = new ArrayList<>();
        Map<User, List<Subscription>> billed = new LinkedHashMap<>();
        for (Subscription subscription : all) {
            if (!BillingService.isRunning(subscription)) continue;
            User user = bySubscription.getOrDefault(subscription.getId(), byCustomer.get(subscription.getCustomer()));
            if (user == null) {
                found.add(new Finding("NO_ACCOUNT", null, null, subscription.getId(), subscription.getStatus()));
            } else {
                billed.computeIfAbsent(user, u -> new ArrayList<>()).add(subscription);
            }
        }

        billed.forEach((user, subscriptions) -> {
            boolean disabled = user.isLocked() || user.getDeletedAt() != null;
            if (subscriptions.size() > 1) {
                found.add(finding("DOUBLE_SUBSCRIPTION", user, subscriptions.get(0).getId(),
                        subscriptions.stream().map(Subscription::getId).collect(Collectors.joining(", "))));
            }
            for (Subscription s : subscriptions) {
                if ("past_due".equals(s.getStatus()) || "unpaid".equals(s.getStatus())) {
                    found.add(finding("OVERDUE", user, s.getId(), s.getStatus()));
                }
                if (disabled && !Boolean.TRUE.equals(s.getCancelAtPeriodEnd())) {
                    found.add(finding("BILLED_WHILE_DISABLED", user, s.getId(), s.getStatus()));
                }
            }
            if (subscriptions.stream().noneMatch(s -> granted(s, user, alone.get(s.getId())))) {
                Subscription first = subscriptions.get(0);
                found.add(finding("PLAN_MISMATCH", user, first.getId(), "Konto " + user.getPlan() + ", Stripe "
                        + billing.planOf(first).map(Enum::name).orElse("unbekannter Preis")));
            }
        });

        for (User user : users) {
            String id = user.getStripeSubscriptionId();
            if (id != null && all.stream().noneMatch(s -> s.getId().equals(id) && BillingService.isRunning(s))) {
                found.add(finding("STALE_SUBSCRIPTION", user, id, user.getPlan().name()));
            }
        }
        alone.forEach((id, key) -> {
            if (all.stream().noneMatch(s -> s.getId().equals(id) && BillingService.isRunning(s))) {
                User owner = byEmail.get(key.getEmail().toLowerCase());
                found.add(finding("STALE_SUBSCRIPTION", owner, id, "Abo des API-Keys"));
            }
        });
        return found;
    }

    private boolean granted(Subscription subscription, User user, ApiKey alone) {
        Optional<User.Plan> plan = billing.planOf(subscription);
        if (alone == null) return plan.equals(Optional.of(user.getPlan()));
        return plan.map(ApiKeyService::keyPlan).equals(Optional.of(alone.getPlan()));
    }

    private static Finding finding(String type, User user, String subscriptionId, String detail) {
        return new Finding(type, user.getId(), user.getEmail(), subscriptionId, detail);
    }
}
