package io.removebackground.api.service;

import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.StripeException;
import com.stripe.model.Subscription;
import com.stripe.model.SubscriptionItem;
import io.removebackground.api.model.ApiKey;
import io.removebackground.api.model.User;
import io.removebackground.api.repository.ApiKeyRepository;
import io.removebackground.api.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What a subscription grants and how it changes. Stripe is the source of truth: state is read from it
 * and then stored. Calls to Stripe happen outside database transactions.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BillingService {

    private final StripeGateway stripe;
    private final UserService userService;
    private final ApiKeyService apiKeyService;
    private final UserRepository userRepository;
    private final ApiKeyRepository apiKeyRepository;

    @Value("${app.stripe.starter-price-id:}")
    private String starterPriceId;

    @Value("${app.stripe.pro-price-id:}")
    private String proPriceId;

    /** An ended subscription never charges again. */
    public static boolean hasEnded(Subscription subscription) {
        return "canceled".equals(subscription.getStatus()) || "incomplete_expired".equals(subscription.getStatus());
    }

    /** A running subscription is billed, so its owner must not get a second one. */
    public static boolean isRunning(Subscription subscription) {
        return !hasEnded(subscription) && !"incomplete".equals(subscription.getStatus());
    }

    /** The plan a subscription pays for; empty for a price this application does not know. */
    public Optional<User.Plan> planOf(Subscription subscription) {
        return planItem(subscription).flatMap(item -> {
            String price = item.getPrice().getId();
            if (price.equals(starterPriceId)) return Optional.of(User.Plan.STARTER);
            if (price.equals(proPriceId)) return Optional.of(User.Plan.PRO);
            return Optional.empty();
        });
    }

    private Optional<SubscriptionItem> planItem(Subscription subscription) {
        if (subscription.getItems() == null) return Optional.empty();
        return subscription.getItems().getData().stream().findFirst();
    }

    /** The subscription that bills this account: the stored one, else another of the same customer. */
    public Optional<Subscription> runningSubscription(User user) throws StripeException {
        Optional<Subscription> stored = retrieveIfKnown(user.getStripeSubscriptionId())
                .filter(BillingService::isRunning);
        if (stored.isPresent() || user.getStripeCustomerId() == null) return stored;
        return stripe.listByCustomer(user.getStripeCustomerId()).stream()
                .filter(BillingService::isRunning)
                .findFirst();
    }

    public Optional<Subscription> retrieveIfKnown(String subscriptionId) throws StripeException {
        if (subscriptionId == null || subscriptionId.isBlank()) return Optional.empty();
        try {
            return Optional.of(stripe.retrieve(subscriptionId));
        } catch (InvalidRequestException e) {
            if (!"resource_missing".equals(e.getCode())) throw e;
            log.warn("Stripe does not know subscription {}", subscriptionId);
            return Optional.empty();
        }
    }

    /**
     * Stores a running subscription on its account, in case no event ever did. Nothing is taken over
     * that Stripe no longer collects money for, or that would displace a subscription the key pays alone;
     * the answer is then false.
     */
    public boolean adopt(User user, Subscription subscription) throws StripeException {
        if (Set.of("unpaid", "paused").contains(subscription.getStatus())) return false;
        String keysOwn = apiKeyRepository.findByEmailIgnoreCase(user.getEmail())
                .map(ApiKey::getStripeSubscriptionId)
                .filter(id -> !id.equals(user.getStripeSubscriptionId()) && !id.equals(subscription.getId()))
                .orElse(null);
        if (retrieveIfKnown(keysOwn).filter(BillingService::isRunning).isPresent()) {
            log.warn("The API key of {} has its own subscription {}; {} is not taken over",
                    user.getEmail(), keysOwn, subscription.getId());
            return false;
        }
        store(Optional.of(user), apiKeyService.findBySubscriptionId(subscription.getId()), subscription);
        return true;
    }

    /** Stores what a subscription grants now, for the account and the API key that hold its ID. */
    public void sync(String subscriptionId) throws StripeException {
        // A lookup by null would match every account without a subscription.
        if (subscriptionId == null) return;
        Optional<User> user = userRepository.findByStripeSubscriptionId(subscriptionId);
        Optional<ApiKey> key = apiKeyService.findBySubscriptionId(subscriptionId);
        // Not one of ours, or already replaced: the end of an old subscription must not touch the account.
        if (user.isEmpty() && key.isEmpty()) return;

        Subscription subscription = stripe.retrieve(subscriptionId);
        if (hasEnded(subscription)) {
            // Another running subscription of the same customer takes over, otherwise the plan is FREE.
            subscription = stripe.listByCustomer(subscription.getCustomer()).stream()
                    .filter(other -> !other.getId().equals(subscriptionId) && isRunning(other))
                    .findFirst()
                    .orElse(null);
        } else if (!isRunning(subscription)) {
            return;
        }
        store(user, key, subscription);
    }

    private void store(Optional<User> user, Optional<ApiKey> key, Subscription subscription) {
        Optional<User.Plan> known = subscription == null ? Optional.of(User.Plan.FREE) : planOf(subscription);
        // An unknown price keeps the holder's plan; the ID and the end date are recorded all the same.
        if (known.isEmpty()) log.warn("Subscription {} has an unknown price; plan left as it is", subscription.getId());
        String id = subscription == null ? null : subscription.getId();
        Instant cancelAt = subscription == null ? null : cancelAt(subscription);
        user.ifPresent(u -> userService.setSubscription(u.getEmail(), known.orElse(u.getPlan()), id, cancelAt));
        key.ifPresent(k -> apiKeyService.upgradePlan(k.getKey(),
                known.map(ApiKeyService::keyPlan).orElse(k.getPlan()), id));
    }

    private static Instant cancelAt(Subscription subscription) {
        Long end = Boolean.TRUE.equals(subscription.getCancelAtPeriodEnd())
                ? subscription.getCurrentPeriodEnd()
                : subscription.getCancelAt();
        return end == null ? null : Instant.ofEpochSecond(end);
    }

    public void completeCheckout(String apiKeyToken, String customerId, String subscriptionId) throws StripeException {
        if (subscriptionId == null) return;
        Subscription subscription = stripe.retrieve(subscriptionId);
        // Answered with an error, so that Stripe delivers the event again once the payment is through.
        if ("incomplete".equals(subscription.getStatus())) {
            throw new IllegalStateException("Subscription " + subscriptionId + " is not paid yet");
        }
        // The event may arrive again long after the subscription ended.
        if (!isRunning(subscription)) return;

        if (apiKeyToken != null && !apiKeyToken.isBlank()) {
            planOf(subscription).ifPresent(plan ->
                    apiKeyService.upgradePlan(apiKeyToken, ApiKeyService.keyPlan(plan), subscriptionId));
        } else if (customerId != null) {
            userRepository.findByStripeCustomerId(customerId).ifPresent(user -> {
                if (user.getStripeSubscriptionId() != null && !user.getStripeSubscriptionId().equals(subscriptionId)) {
                    log.warn("Customer {} bought {} while {} is stored: check for a double subscription",
                            customerId, subscriptionId, user.getStripeSubscriptionId());
                }
                store(Optional.of(user), Optional.empty(), subscription);
            });
        }
    }

    /**
     * Moves the running subscription to another price. The result carries a pending update while the
     * payment is still open; the plan changes only once Stripe has applied it.
     */
    public Subscription upgrade(User user, Subscription subscription, String priceId) throws StripeException {
        Optional<ApiKey> key = apiKeyService.findBySubscriptionId(subscription.getId());
        String itemId = planItem(subscription).map(SubscriptionItem::getId).orElseThrow();
        Subscription updated = stripe.changePrice(subscription, itemId, priceId);
        if (updated.getPendingUpdate() != null) return updated;
        store(Optional.of(user), key, updated);

        // Buying a higher plan also withdraws a cancellation. Only now, and in its own request: Stripe
        // may refuse it together with a pending update, and an unpaid change must not renew anything.
        if (Boolean.TRUE.equals(updated.getCancelAtPeriodEnd())) {
            try {
                store(Optional.of(user), key, stripe.setCancelAtPeriodEnd(updated, false));
            } catch (StripeException e) {
                // The upgrade is paid and stored; the cancellation can be withdrawn in the account.
                log.error("Could not withdraw the cancellation of {}", updated.getId(), e);
            }
        }
        return updated;
    }

    /** What Stripe holds for this account, by ID: the stored subscription and the customer's others. */
    public Map<String, Subscription> subscriptionsOf(User user) throws StripeException {
        Map<String, Subscription> subscriptions = new LinkedHashMap<>();
        retrieveIfKnown(user.getStripeSubscriptionId()).ifPresent(s -> subscriptions.put(s.getId(), s));
        if (user.getStripeCustomerId() != null) {
            stripe.listByCustomer(user.getStripeCustomerId()).forEach(s -> subscriptions.putIfAbsent(s.getId(), s));
        }
        return subscriptions;
    }

    /**
     * Sets the account to what Stripe bills right now; without a running subscription that is FREE.
     * Returns false, and changes nothing, if the price is unknown.
     */
    public boolean reconcile(User user) throws StripeException {
        Subscription subscription = runningSubscription(user).orElse(null);
        if (subscription != null && planOf(subscription).isEmpty()) return false;
        store(Optional.of(user), Optional.empty(), subscription);
        return true;
    }

    /**
     * Stops every subscription of the account at the end of its paid period.
     * Returns false if there is nothing to cancel.
     */
    public boolean cancelAtPeriodEnd(User user) throws StripeException {
        Map<String, Subscription> subscriptions = subscriptionsOf(user);
        if (subscriptions.isEmpty()) return false;

        List<Subscription> running = new ArrayList<>();
        for (Subscription subscription : subscriptions.values()) {
            if (!isRunning(subscription)) continue;
            if (!Boolean.TRUE.equals(subscription.getCancelAtPeriodEnd())) {
                subscription = stripe.setCancelAtPeriodEnd(subscription, true);
                log.info("Subscription {} of {} ends with its period", subscription.getId(), user.getEmail());
            }
            running.add(subscription);
        }
        // Not in the list if the account never stored an ID, or Stripe no longer knows it.
        if (subscriptions.containsKey(user.getStripeSubscriptionId())) sync(user.getStripeSubscriptionId());
        else if (!running.isEmpty()) adopt(user, running.get(0));
        return true;
    }

    /** Withdraws a cancellation. Returns false if there is no running subscription to keep. */
    public boolean resume(User user) throws StripeException {
        Optional<Subscription> subscription = retrieveIfKnown(user.getStripeSubscriptionId());
        if (subscription.isEmpty()) return false;
        boolean running = isRunning(subscription.get());
        if (running) stripe.setCancelAtPeriodEnd(subscription.get(), false);
        sync(subscription.get().getId());
        return running;
    }
}
