package io.removebackground.api.service;

import com.stripe.Stripe;
import com.stripe.exception.StripeException;
import com.stripe.model.Customer;
import com.stripe.model.Subscription;
import com.stripe.model.checkout.Session;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.SubscriptionListParams;
import com.stripe.param.SubscriptionUpdateParams;
import com.stripe.param.checkout.SessionCreateParams;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Every call to Stripe goes through here, so that the billing rules can be tested without Stripe. */
@Component
public class StripeGateway {

    @Value("${app.stripe.secret-key:}")
    private String secretKey;

    @PostConstruct
    void init() {
        if (!secretKey.isBlank()) Stripe.apiKey = secretKey;
    }

    public Subscription retrieve(String subscriptionId) throws StripeException {
        return Subscription.retrieve(subscriptionId);
    }

    /** The customer's subscriptions that Stripe has not cancelled. */
    public List<Subscription> listByCustomer(String customerId) throws StripeException {
        List<Subscription> result = new ArrayList<>();
        Subscription.list(SubscriptionListParams.builder().setCustomer(customerId).setLimit(100L).build())
                .autoPagingIterable()
                .forEach(result::add);
        return result;
    }

    /** Every subscription that Stripe has not cancelled. */
    public List<Subscription> listAll() throws StripeException {
        List<Subscription> result = new ArrayList<>();
        Subscription.list(SubscriptionListParams.builder().setLimit(100L).build())
                .autoPagingIterable()
                .forEach(result::add);
        return result;
    }

    /**
     * Moves the running subscription to another price and bills the difference at once. If the payment
     * fails or needs the customer, Stripe leaves the subscription unchanged with a pending update.
     */
    public Subscription changePrice(Subscription subscription, String itemId, String priceId) throws StripeException {
        return subscription.update(SubscriptionUpdateParams.builder()
                .addItem(SubscriptionUpdateParams.Item.builder().setId(itemId).setPrice(priceId).build())
                .setProrationBehavior(SubscriptionUpdateParams.ProrationBehavior.ALWAYS_INVOICE)
                .setPaymentBehavior(SubscriptionUpdateParams.PaymentBehavior.PENDING_IF_INCOMPLETE)
                .addExpand("latest_invoice")
                .build());
    }

    public Subscription setCancelAtPeriodEnd(Subscription subscription, boolean cancel) throws StripeException {
        return subscription.update(SubscriptionUpdateParams.builder().setCancelAtPeriodEnd(cancel).build());
    }

    /** Ends the subscription immediately. */
    public void cancelNow(Subscription subscription) throws StripeException {
        subscription.cancel();
    }

    /** Returns the ID of the new customer. */
    public String createCustomer(String email) throws StripeException {
        return Customer.create(CustomerCreateParams.builder().setEmail(email).build()).getId();
    }

    /** Returns the URL of a checkout page for one subscription. Customer or reference may be null. */
    public String checkoutUrl(String customerId, String clientReferenceId, String priceId,
                              String successUrl, String cancelUrl) throws StripeException {
        SessionCreateParams.Builder params = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
                .addLineItem(SessionCreateParams.LineItem.builder().setPrice(priceId).setQuantity(1L).build())
                .setSuccessUrl(successUrl)
                .setCancelUrl(cancelUrl);
        if (customerId != null) params.setCustomer(customerId);
        if (clientReferenceId != null) params.setClientReferenceId(clientReferenceId);
        return Session.create(params.build()).getUrl();
    }
}
