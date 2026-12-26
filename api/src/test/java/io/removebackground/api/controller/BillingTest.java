package io.removebackground.api.controller;

import com.stripe.exception.ApiConnectionException;
import com.stripe.model.Subscription;
import com.stripe.net.ApiResource;
import io.removebackground.api.model.ApiKey;
import io.removebackground.api.model.User;
import io.removebackground.api.repository.ApiKeyRepository;
import io.removebackground.api.repository.UserRepository;
import io.removebackground.api.security.JwtUtil;
import io.removebackground.api.service.StripeGateway;
import io.removebackground.api.service.WorkerClient;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Subscriptions, their end and upgrade, and what a locked account may still do with its API key. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "management.health.redis.enabled=false",
        "app.jwt.secret=test-jwt-secret-at-least-32-bytes-long-for-hs256",
        "spring.mail.host=localhost",
        "spring.mail.port=1",
        "spring.mail.username=test",
        "spring.mail.password=test",
        "spring.data.redis.port=1",
        "app.storage.path=target/test-storage",
        "app.stripe.secret-key=sk_test_dummy",
        "app.stripe.webhook-secret=" + BillingTest.WEBHOOK_SECRET,
        "app.stripe.starter-price-id=price_starter",
        "app.stripe.pro-price-id=price_pro",
})
class BillingTest {

    static final String WEBHOOK_SECRET = "whsec_test";
    private static final long PERIOD_END = 1_900_000_000L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private ApiKeyRepository keys;

    @Autowired
    private JwtUtil jwtUtil;

    @MockitoBean
    private StripeGateway stripe;

    @MockitoBean
    private WorkerClient workerClient;

    // ── End of a subscription ────────────────────────────────────────────────

    @Test
    void endedSubscriptionDowngradesTheAccountAndItsExistingKey() throws Exception {
        User user = account(User.Plan.PRO, newId("sub"));
        ApiKey key = keyOf(user, ApiKey.Plan.PRO, user.getStripeSubscriptionId());
        stripeHas(subscription(user.getStripeSubscriptionId(), user, "canceled", "price_pro"));

        assertThat(webhook("customer.subscription.deleted", user.getStripeSubscriptionId())).isEqualTo(200);

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.FREE);
        assertThat(reload(user).getStripeSubscriptionId()).isNull();
        assertThat(reload(key).getPlan()).isEqualTo(ApiKey.Plan.FREE);
        assertThat(reload(key).getStripeSubscriptionId()).isNull();
    }

    @Test
    void endOfAnotherSubscriptionLeavesTheAccountAlone() throws Exception {
        User user = account(User.Plan.PRO, newId("sub"));
        String old = newId("sub");
        stripeHas(subscription(old, user, "canceled", "price_starter"));

        assertThat(webhook("customer.subscription.deleted", old)).isEqualTo(200);

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.PRO);
        assertThat(reload(user).getStripeSubscriptionId()).isEqualTo(user.getStripeSubscriptionId());
    }

    @Test
    void anotherRunningSubscriptionTakesOver() throws Exception {
        User user = account(User.Plan.PRO, newId("sub"));
        String other = newId("sub");
        stripeHas(subscription(user.getStripeSubscriptionId(), user, "canceled", "price_pro"));
        when(stripe.listByCustomer(user.getStripeCustomerId()))
                .thenReturn(List.of(subscription(other, user, "active", "price_starter")));

        webhook("customer.subscription.deleted", user.getStripeSubscriptionId());

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.STARTER);
        assertThat(reload(user).getStripeSubscriptionId()).isEqualTo(other);
    }

    @Test
    void completedCheckoutGrantsThePlan() throws Exception {
        User user = account(User.Plan.FREE, null);
        String sub = newId("sub");
        stripeHas(subscription(sub, user, "active", "price_pro"));

        webhookObject("checkout.session.completed",
                "{\"id\":\"cs_1\",\"object\":\"checkout.session\",\"customer\":\"%s\",\"subscription\":\"%s\"}"
                        .formatted(user.getStripeCustomerId(), sub));

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.PRO);
        assertThat(reload(user).getStripeSubscriptionId()).isEqualTo(sub);
    }

    @Test
    void repeatedCheckoutEventOfAnEndedSubscriptionGrantsNothing() throws Exception {
        User user = account(User.Plan.FREE, null);
        String sub = newId("sub");
        stripeHas(subscription(sub, user, "canceled", "price_pro"));

        webhookObject("checkout.session.completed",
                "{\"id\":\"cs_1\",\"object\":\"checkout.session\",\"customer\":\"%s\",\"subscription\":\"%s\"}"
                        .formatted(user.getStripeCustomerId(), sub));

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.FREE);
    }

    @Test
    void failedWebhookIsReportedSoThatStripeRetries() throws Exception {
        User user = account(User.Plan.PRO, newId("sub"));
        when(stripe.retrieve(user.getStripeSubscriptionId())).thenThrow(new IllegalStateException("Stripe is down"));

        assertThat(webhook("customer.subscription.deleted", user.getStripeSubscriptionId())).isEqualTo(500);
    }

    // ── One subscription per account ─────────────────────────────────────────

    @Test
    void runningSubscriptionBlocksASecondCheckout() throws Exception {
        User user = account(User.Plan.STARTER, newId("sub"));
        stripeHas(subscription(user.getStripeSubscriptionId(), user, "active", "price_starter"));

        assertThat(checkout(user, "PRO").getContentAsString()).contains("SUBSCRIPTION_EXISTS");
        assertThat(checkout(user, "STARTER").getContentAsString()).contains("ALREADY_SUBSCRIBED");

        verify(stripe, never()).checkoutUrl(any(), any(), any(), any(), any());
    }

    @Test
    void subscriptionTheAccountDoesNotKnowYetAlsoBlocksCheckout() throws Exception {
        User user = account(User.Plan.FREE, null);
        when(stripe.listByCustomer(user.getStripeCustomerId()))
                .thenReturn(List.of(subscription(newId("sub"), user, "active", "price_starter")));

        assertThat(checkout(user, "STARTER").getStatus()).isEqualTo(409);
    }

    @Test
    void endedSubscriptionDoesNotBlockCheckout() throws Exception {
        User user = account(User.Plan.STARTER, newId("sub"));
        stripeHas(subscription(user.getStripeSubscriptionId(), user, "canceled", "price_starter"));
        when(stripe.checkoutUrl(eq(user.getStripeCustomerId()), isNull(), eq("price_pro"), any(), any()))
                .thenReturn("https://checkout.example/session");

        MockHttpServletResponse response = checkout(user, "PRO");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("https://checkout.example/session");
    }

    @Test
    void upgradeChangesTheRunningSubscription() throws Exception {
        User user = account(User.Plan.STARTER, newId("sub"));
        ApiKey key = keyOf(user, ApiKey.Plan.STARTER, user.getStripeSubscriptionId());
        Subscription running = subscription(user.getStripeSubscriptionId(), user, "active", "price_starter");
        stripeHas(running);
        when(stripe.changePrice(any(), eq("si_" + running.getId()), eq("price_pro")))
                .thenReturn(subscription(running.getId(), user, "active", "price_pro"));

        MockHttpServletResponse response = upgrade(user, "PRO");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"plan\":\"PRO\"");
        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.PRO);
        assertThat(reload(key).getPlan()).isEqualTo(ApiKey.Plan.PRO);
        verify(stripe, never()).checkoutUrl(any(), any(), any(), any(), any());
    }

    @Test
    void upgradeThatStillNeedsPaymentGrantsNothing() throws Exception {
        User user = account(User.Plan.STARTER, newId("sub"));
        Subscription running = subscription(user.getStripeSubscriptionId(), user, "active", "price_starter");
        stripeHas(running);
        Subscription pending = ApiResource.GSON.fromJson("""
                {"id":"%s","status":"active","pending_update":{"expires_at":%d},
                 "latest_invoice":{"id":"in_1","object":"invoice","hosted_invoice_url":"https://pay.example/in_1"}}
                """.formatted(running.getId(), PERIOD_END), Subscription.class);
        when(stripe.changePrice(any(), any(), any())).thenReturn(pending);

        MockHttpServletResponse response = upgrade(user, "PRO");

        assertThat(response.getContentAsString()).contains("\"paymentUrl\":\"https://pay.example/in_1\"");
        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.STARTER);
    }

    @Test
    void appliedPendingUpdateGrantsThePlan() throws Exception {
        User user = account(User.Plan.STARTER, newId("sub"));
        stripeHas(subscription(user.getStripeSubscriptionId(), user, "active", "price_pro"));

        webhook("customer.subscription.pending_update_applied", user.getStripeSubscriptionId());

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.PRO);
    }

    @Test
    void upgradeToTheSameOrALowerPlanOrWithoutSubscriptionIsRefused() throws Exception {
        User pro = account(User.Plan.PRO, newId("sub"));
        stripeHas(subscription(pro.getStripeSubscriptionId(), pro, "active", "price_pro"));

        assertThat(upgrade(pro, "STARTER").getStatus()).isEqualTo(409);
        assertThat(upgrade(account(User.Plan.FREE, null), "PRO").getContentAsString()).contains("NO_SUBSCRIPTION");
        verify(stripe, never()).changePrice(any(), any(), any());
    }

    @Test
    void theKeyCheckoutIsGone() throws Exception {
        ApiKey key = keyOf(account(User.Plan.FREE, null), ApiKey.Plan.FREE, null);

        MockHttpServletResponse response = mockMvc.perform(post("/api/v1/stripe/checkout")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"plan\":\"PRO\",\"apiKey\":\"%s\"}".formatted(key.getKey())))
                .andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(404);
        verifyNoInteractions(stripe);
    }

    @Test
    void aSessionOpenedByTheFormerKeyCheckoutStillReachesItsKey() throws Exception {
        User user = account(User.Plan.FREE, null);
        ApiKey key = keyOf(user, ApiKey.Plan.FREE, null);
        String sub = newId("sub");
        stripeHas(subscription(sub, user, "active", "price_pro"));

        // That checkout named no customer, so the event carries one that no account holds.
        int status = webhookObject("checkout.session.completed",
                "{\"object\":\"checkout.session\",\"customer\":\"%s\",\"client_reference_id\":\"%s\",\"subscription\":\"%s\"}"
                        .formatted(newId("cus"), key.getKey(), sub));

        assertThat(status).isEqualTo(200);
        assertThat(reload(key).getPlan()).isEqualTo(ApiKey.Plan.PRO);
        assertThat(reload(key).getStripeSubscriptionId()).isEqualTo(sub);
    }

    // ── Cancellation ─────────────────────────────────────────────────────────

    @Test
    void cancellingKeepsThePlanUntilThePeriodEnds() throws Exception {
        User user = account(User.Plan.PRO, newId("sub"));
        stripeHas(subscription(user.getStripeSubscriptionId(), user, "active", "price_pro"));
        stripeSchedulesCancellations();

        assertThat(as(user, post("/api/v1/user/cancel-subscription")).getStatus()).isEqualTo(200);

        verify(stripe).setCancelAtPeriodEnd(any(), eq(true));
        verify(stripe, never()).cancelNow(any());
        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.PRO);
        assertThat(reload(user).getSubscriptionCancelAt()).isEqualTo(Instant.ofEpochSecond(PERIOD_END));
        assertThat(as(user, get("/api/v1/auth/me")).getContentAsString())
                .contains("\"subscriptionCancelAt\":\"" + Instant.ofEpochSecond(PERIOD_END) + "\"");
    }

    @Test
    void cancellingStopsEverySubscriptionOfTheCustomer() throws Exception {
        User user = account(User.Plan.PRO, newId("sub"));
        Subscription current = subscription(user.getStripeSubscriptionId(), user, "active", "price_pro");
        String forgotten = newId("sub");
        stripeHas(current);
        when(stripe.listByCustomer(user.getStripeCustomerId()))
                .thenReturn(List.of(current, subscription(forgotten, user, "active", "price_starter")));
        stripeSchedulesCancellations();

        as(user, post("/api/v1/user/cancel-subscription"));

        verify(stripe).setCancelAtPeriodEnd(argThat(s -> s.getId().equals(forgotten)), eq(true));
        verify(stripe).setCancelAtPeriodEnd(argThat(s -> s.getId().equals(current.getId())), eq(true));
    }

    @Test
    void cancellationCanBeWithdrawn() throws Exception {
        User user = account(User.Plan.PRO, newId("sub"));
        user.setSubscriptionCancelAt(Instant.ofEpochSecond(PERIOD_END));
        users.save(user);
        Subscription cancelling = subscription(user.getStripeSubscriptionId(), user, "active", "price_pro");
        cancelling.setCancelAtPeriodEnd(true);
        stripeHas(cancelling);
        stripeSchedulesCancellations();

        assertThat(as(user, post("/api/v1/user/resume-subscription")).getStatus()).isEqualTo(200);

        verify(stripe).setCancelAtPeriodEnd(any(), eq(false));
        assertThat(reload(user).getSubscriptionCancelAt()).isNull();
    }

    // ── API key of a locked or deleted account ───────────────────────────────

    @Test
    void lockedOrDeletedAccountCannotUseItsKey() throws Exception {
        User locked = account(User.Plan.PRO, null);
        locked.setLocked(true);
        users.save(locked);
        User deleted = account(User.Plan.PRO, null);
        deleted.setDeletedAt(Instant.now());
        users.save(deleted);

        for (User user : List.of(locked, deleted)) {
            MockHttpServletResponse response = mockMvc.perform(multipart("/api/v2/process")
                    .file(new MockMultipartFile("file", "a.png", "image/png", new byte[] {1}))
                    .header("Authorization", "Bearer " + keyOf(user, ApiKey.Plan.PRO, null).getKey()))
                    .andReturn().getResponse();

            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getContentAsString()).contains("ACCOUNT_DISABLED");
            assertThat(reload(user).getMonthlyImageCount()).isZero();
        }
        verifyNoInteractions(workerClient);
    }

    // ── What only Stripe knows ───────────────────────────────────────────────

    @Test
    void anUnknownPriceKeepsThePlanButStillRecordsTheEnd() throws Exception {
        User user = account(User.Plan.PRO, newId("sub"));
        stripeHas(subscription(user.getStripeSubscriptionId(), user, "active", "price_retired"));
        stripeSchedulesCancellations();

        as(user, post("/api/v1/user/cancel-subscription"));

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.PRO);
        assertThat(reload(user).getSubscriptionCancelAt()).isEqualTo(Instant.ofEpochSecond(PERIOD_END));
    }

    @Test
    void aTakeOverOnARetiredPriceStillEndsInFree() throws Exception {
        User user = account(User.Plan.PRO, newId("sub"));
        ApiKey key = keyOf(user, ApiKey.Plan.PRO, user.getStripeSubscriptionId());
        String other = newId("sub");
        stripeHas(subscription(user.getStripeSubscriptionId(), user, "canceled", "price_pro"));
        when(stripe.listByCustomer(user.getStripeCustomerId()))
                .thenReturn(List.of(subscription(other, user, "active", "price_retired")));

        webhook("customer.subscription.deleted", user.getStripeSubscriptionId());

        assertThat(reload(user).getStripeSubscriptionId()).isEqualTo(other);
        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.PRO);

        stripeHas(subscription(other, user, "canceled", "price_retired"));
        when(stripe.listByCustomer(user.getStripeCustomerId())).thenReturn(List.of());
        webhook("customer.subscription.deleted", other);

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.FREE);
        assertThat(reload(key).getPlan()).isEqualTo(ApiKey.Plan.FREE);
    }

    @Test
    void aSubscriptionNoEventEverStoredIsTakenOverBeforeItBlocksCheckout() throws Exception {
        User user = account(User.Plan.FREE, null);
        String sub = newId("sub");
        when(stripe.listByCustomer(user.getStripeCustomerId()))
                .thenReturn(List.of(subscription(sub, user, "active", "price_pro")));

        assertThat(checkout(user, "PRO").getContentAsString()).contains("ALREADY_SUBSCRIBED");

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.PRO);
        assertThat(reload(user).getStripeSubscriptionId()).isEqualTo(sub);
    }

    @Test
    void aPaidUpgradeWhoseEventGotLostIsAppliedOnTheNextAttempt() throws Exception {
        User user = account(User.Plan.STARTER, newId("sub"));
        stripeHas(subscription(user.getStripeSubscriptionId(), user, "active", "price_pro"));

        assertThat(upgrade(user, "PRO").getContentAsString()).contains("ALREADY_SUBSCRIBED");

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.PRO);
        verify(stripe, never()).changePrice(any(), any(), any());
    }

    @Test
    void anUnpaidSubscriptionIsNotTakenOver() throws Exception {
        User user = account(User.Plan.FREE, null);
        when(stripe.listByCustomer(user.getStripeCustomerId()))
                .thenReturn(List.of(subscription(newId("sub"), user, "unpaid", "price_pro")));

        assertThat(checkout(user, "PRO").getStatus()).isEqualTo(409);

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.FREE);
    }

    @Test
    void aSubscriptionTheKeyPaysForAloneIsNotOverwritten() throws Exception {
        User user = account(User.Plan.FREE, null);
        ApiKey key = keyOf(user, ApiKey.Plan.PRO, newId("sub"));
        stripeHas(subscription(key.getStripeSubscriptionId(), user, "active", "price_pro"));
        when(stripe.listByCustomer(user.getStripeCustomerId()))
                .thenReturn(List.of(subscription(newId("sub"), user, "active", "price_starter")));

        assertThat(checkout(user, "STARTER").getStatus()).isEqualTo(409);

        assertThat(reload(key).getStripeSubscriptionId()).isEqualTo(key.getStripeSubscriptionId());
        assertThat(reload(key).getPlan()).isEqualTo(ApiKey.Plan.PRO);
    }

    @Test
    void upgradingIsRefusedWhileTheKeyPaysForItsOwnSubscription() throws Exception {
        User user = account(User.Plan.FREE, null);
        ApiKey key = keyOf(user, ApiKey.Plan.PRO, newId("sub"));
        stripeHas(subscription(key.getStripeSubscriptionId(), user, "active", "price_pro"));
        Subscription running = subscription(newId("sub"), user, "active", "price_starter");
        Subscription upgraded = subscription(running.getId(), user, "active", "price_pro");
        when(stripe.listByCustomer(user.getStripeCustomerId())).thenReturn(List.of(running));
        when(stripe.changePrice(any(), any(), any())).thenReturn(upgraded);

        assertThat(upgrade(user, "PRO").getStatus()).isEqualTo(409);

        verify(stripe, never()).changePrice(any(), any(), any());
        assertThat(reload(key).getStripeSubscriptionId()).isEqualTo(key.getStripeSubscriptionId());
    }

    @Test
    void cancellingAlsoStoresASubscriptionTheAccountDidNotHave() throws Exception {
        User user = account(User.Plan.FREE, null);
        String sub = newId("sub");
        when(stripe.listByCustomer(user.getStripeCustomerId()))
                .thenReturn(List.of(subscription(sub, user, "active", "price_starter")));
        stripeSchedulesCancellations();

        assertThat(as(user, post("/api/v1/user/cancel-subscription")).getStatus()).isEqualTo(200);

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.STARTER);
        assertThat(reload(user).getStripeSubscriptionId()).isEqualTo(sub);
        assertThat(reload(user).getSubscriptionCancelAt()).isEqualTo(Instant.ofEpochSecond(PERIOD_END));
    }

    @Test
    void aCheckoutThatIsNotPaidYetIsDeliveredAgain() throws Exception {
        User user = account(User.Plan.FREE, null);
        String sub = newId("sub");
        stripeHas(subscription(sub, user, "incomplete", "price_pro"));

        int status = webhookObject("checkout.session.completed",
                "{\"id\":\"cs_1\",\"object\":\"checkout.session\",\"customer\":\"%s\",\"subscription\":\"%s\"}"
                        .formatted(user.getStripeCustomerId(), sub));

        assertThat(status).isEqualTo(500);
        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.FREE);
    }

    // ── Upgrading what is not paid, or was cancelled ─────────────────────────

    @Test
    void upgradeWaitsForAnOpenPayment() throws Exception {
        User user = account(User.Plan.STARTER, newId("sub"));
        stripeHas(subscription(user.getStripeSubscriptionId(), user, "past_due", "price_starter"));

        MockHttpServletResponse response = upgrade(user, "PRO");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("PAYMENT_OPEN");
        verify(stripe, never()).changePrice(any(), any(), any());
    }

    @Test
    void aPaidUpgradeWithdrawsTheCancellationInASecondStep() throws Exception {
        User user = cancelledStarter();
        Subscription upgraded = subscription(user.getStripeSubscriptionId(), user, "active", "price_pro");
        upgraded.setCancelAtPeriodEnd(true);
        when(stripe.changePrice(any(), any(), any())).thenReturn(upgraded);
        stripeSchedulesCancellations();

        assertThat(upgrade(user, "PRO").getStatus()).isEqualTo(200);

        verify(stripe).setCancelAtPeriodEnd(upgraded, false);
        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.PRO);
        assertThat(reload(user).getSubscriptionCancelAt()).isNull();
    }

    @Test
    void anUnpaidUpgradeLeavesTheCancellationInPlace() throws Exception {
        User user = cancelledStarter();
        Subscription pending = ApiResource.GSON.fromJson("""
                {"id":"%s","status":"active","cancel_at_period_end":true,"pending_update":{"expires_at":%d},
                 "latest_invoice":{"id":"in_1","object":"invoice","hosted_invoice_url":"https://pay.example/in_1"}}
                """.formatted(user.getStripeSubscriptionId(), PERIOD_END), Subscription.class);
        when(stripe.changePrice(any(), any(), any())).thenReturn(pending);

        assertThat(upgrade(user, "PRO").getContentAsString()).contains("paymentUrl");

        verify(stripe, never()).setCancelAtPeriodEnd(any(), anyBoolean());
    }

    @Test
    void aFailedWithdrawalDoesNotReportAPaidUpgradeAsFailed() throws Exception {
        User user = cancelledStarter();
        Subscription upgraded = subscription(user.getStripeSubscriptionId(), user, "active", "price_pro");
        upgraded.setCancelAtPeriodEnd(true);
        when(stripe.changePrice(any(), any(), any())).thenReturn(upgraded);
        when(stripe.setCancelAtPeriodEnd(any(), anyBoolean())).thenThrow(new ApiConnectionException("Stripe is down"));

        assertThat(upgrade(user, "PRO").getStatus()).isEqualTo(200);

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.PRO);
        assertThat(reload(user).getSubscriptionCancelAt()).isEqualTo(Instant.ofEpochSecond(PERIOD_END));
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private static String newId(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "");
    }

    private User account(User.Plan plan, String subscriptionId) {
        User user = new User(UUID.randomUUID() + "@example.com", "unused");
        user.setPlan(plan);
        user.setEmailVerified(true);
        user.setStripeCustomerId(newId("cus"));
        user.setStripeSubscriptionId(subscriptionId);
        return users.save(user);
    }

    /** A Starter account whose subscription ends with its period. */
    private User cancelledStarter() throws Exception {
        User user = account(User.Plan.STARTER, newId("sub"));
        Subscription running = subscription(user.getStripeSubscriptionId(), user, "active", "price_starter");
        running.setCancelAtPeriodEnd(true);
        stripeHas(running);
        return user;
    }

    private ApiKey keyOf(User user, ApiKey.Plan plan, String subscriptionId) {
        ApiKey key = new ApiKey(newId("rmbg"), user.getEmail());
        key.setPlan(plan);
        key.setStripeSubscriptionId(subscriptionId);
        return keys.save(key);
    }

    private User reload(User user) {
        return users.findById(user.getId()).orElseThrow();
    }

    private ApiKey reload(ApiKey key) {
        return keys.findById(key.getKey()).orElseThrow();
    }

    private static Subscription subscription(String id, User owner, String status, String priceId) {
        return ApiResource.GSON.fromJson("""
                {"id":"%s","object":"subscription","customer":"%s","status":"%s",
                 "cancel_at_period_end":false,"current_period_end":%d,
                 "items":{"object":"list","data":[{"id":"si_%s","object":"subscription_item",
                          "price":{"id":"%s","object":"price"}}]}}
                """.formatted(id, owner.getStripeCustomerId(), status, PERIOD_END, id, priceId), Subscription.class);
    }

    private void stripeHas(Subscription subscription) throws Exception {
        when(stripe.retrieve(subscription.getId())).thenReturn(subscription);
    }

    private void stripeSchedulesCancellations() throws Exception {
        when(stripe.setCancelAtPeriodEnd(any(), anyBoolean())).thenAnswer(call -> {
            Subscription subscription = call.getArgument(0);
            subscription.setCancelAtPeriodEnd(call.getArgument(1));
            return subscription;
        });
    }

    private MockHttpServletResponse checkout(User user, String plan) throws Exception {
        return as(user, post("/api/v1/user/checkout")
                .contentType(MediaType.APPLICATION_JSON).content("{\"plan\":\"" + plan + "\"}"));
    }

    private MockHttpServletResponse upgrade(User user, String plan) throws Exception {
        return as(user, post("/api/v1/user/upgrade")
                .contentType(MediaType.APPLICATION_JSON).content("{\"plan\":\"" + plan + "\"}"));
    }

    private MockHttpServletResponse as(
            User user, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.cookie(new Cookie("auth_token", jwtUtil.generate(user.getEmail()))))
                .andReturn().getResponse();
    }

    @Test
    void aFailedLookupForTheRecordDoesNotStopAnEvent() throws Exception {
        User first = account(User.Plan.FREE, null);
        User second = account(User.Plan.FREE, null);
        second.setStripeCustomerId(first.getStripeCustomerId());
        users.save(second);

        assertThat(webhookObject("customer.created",
                "{\"customer\":\"%s\"}".formatted(first.getStripeCustomerId()))).isEqualTo(200);
    }

    private int webhook(String type, String subscriptionId) throws Exception {
        return webhookObject(type, "{\"id\":\"%s\",\"object\":\"subscription\"}".formatted(subscriptionId));
    }

    /** A webhook as Stripe signs it, from an endpoint whose API version differs from the library's. */
    private int webhookObject(String type, String object) throws Exception {
        String payload = """
                {"id":"%s","object":"event","api_version":"2025-01-27.acacia","type":"%s","data":{"object":%s}}
                """.formatted(newId("evt"), type, object);
        long timestamp = Instant.now().getEpochSecond();
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = HexFormat.of().formatHex(
                mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8)));
        return mockMvc.perform(post("/api/v1/stripe/webhook")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Stripe-Signature", "t=" + timestamp + ",v1=" + signature)
                .content(payload))
                .andReturn().getResponse().getStatus();
    }
}
