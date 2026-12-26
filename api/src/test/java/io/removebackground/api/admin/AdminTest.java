package io.removebackground.api.admin;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.stripe.exception.ApiConnectionException;
import com.stripe.model.Subscription;
import com.stripe.net.ApiResource;
import io.removebackground.api.model.ApiKey;
import io.removebackground.api.model.User;
import io.removebackground.api.repository.ApiKeyRepository;
import io.removebackground.api.repository.UserRepository;
import io.removebackground.api.security.JwtUtil;
import io.removebackground.api.service.EmailService;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** The admin panel's rules: who gets in, what each action may do, and what it must leave alone. */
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
        "app.worker.url=http://localhost:1",
        "app.storage.path=target/test-storage",
        "app.stripe.secret-key=sk_test_dummy",
        "app.stripe.webhook-secret=whsec_test",
        "app.stripe.starter-price-id=price_starter",
        "app.stripe.pro-price-id=price_pro",
})
class AdminTest {

    private static final long PERIOD_END = 1_900_000_000L;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private ApiKeyRepository keys;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired
    private ActivityLog activity;

    @Autowired
    private ObjectMapper json;

    @MockitoBean
    private StripeGateway stripe;

    @MockitoBean
    private WorkerClient workerClient;

    @MockitoBean
    private EmailService mail;

    // ── Access ───────────────────────────────────────────────────────────────

    @Test
    void onlyAdminsGetIn() throws Exception {
        User user = account(User.Plan.FREE, null);
        for (MockHttpServletRequestBuilder request : List.of(
                get("/api/v1/admin/users"), get("/api/v1/admin/system"), get("/api/v1/admin/activity"),
                get("/api/v1/admin/attention"), post("/api/v1/admin/stripe/compare"),
                delete("/api/v1/admin/users/" + user.getId()))) {
            assertThat(as(user, request).getStatus()).isEqualTo(403);
        }
        assertThat(mockMvc.perform(get("/api/v1/admin/users")).andReturn().getResponse().getStatus())
                .isIn(401, 403);
        assertThat(reload(user).getDeletedAt()).isNull();
    }

    // ── The list ─────────────────────────────────────────────────────────────

    @Test
    void listHidesTheApiKeyAndShowsTheCurrentMonth() throws Exception {
        User user = account(User.Plan.STARTER, null);
        user.setMonthlyImageCount(12);
        user.setMonthlyApiJobCount(12);
        user.setMonthlyImageResetAt(Instant.now().minus(40, ChronoUnit.DAYS));
        users.save(user);
        ApiKey key = keyOf(user, ApiKey.Plan.STARTER, null);
        key.setMonthlyUsage(7);
        key.setResetMonth("2000-01");
        keys.save(key);

        MockHttpServletResponse response = as(admin(), get("/api/v1/admin/users"));

        assertThat(response.getContentAsString()).doesNotContain(key.getKey());
        JsonNode row = rowOf(response, user);
        assertThat(row.get("apiKeyToken").asText()).startsWith(key.getKey().substring(0, 9)).endsWith("…");
        assertThat(row.get("monthlyUsageTotal").asInt()).isZero();
        assertThat(row.get("monthlyUsageApi").asInt()).isZero();
        assertThat(row.get("apiKeyMonthlyUsage").asInt()).isZero();
        assertThat(row.get("apiKeyRemaining").asInt()).isEqualTo(500);
    }

    // ── Plan, lock, delete ───────────────────────────────────────────────────

    @Test
    void planChangeUpdatesTheApiKey() throws Exception {
        User user = account(User.Plan.FREE, null);
        ApiKey key = keyOf(user, ApiKey.Plan.FREE, null);

        assertThat(plan(user, "PRO").getStatus()).isEqualTo(200);

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.PRO);
        assertThat(keys.findById(key.getKey()).orElseThrow().getPlan()).isEqualTo(ApiKey.Plan.PRO);
    }

    @Test
    void planOfASubscriberIsNotChangedByHand() throws Exception {
        User user = account(User.Plan.STARTER, newId("sub"));

        MockHttpServletResponse response = plan(user, "FREE");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("HAS_SUBSCRIPTION");
        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.STARTER);
    }

    @Test
    void adminAccountsCanNeitherBeLockedNorDeleted() throws Exception {
        User other = admin();

        assertThat(lock(other).getStatus()).isEqualTo(409);
        assertThat(as(admin(), delete("/api/v1/admin/users/" + other.getId())).getStatus()).isEqualTo(409);

        assertThat(reload(other).isLocked()).isFalse();
        assertThat(reload(other).getDeletedAt()).isNull();
    }

    @Test
    void deletingAnAccountEndsItsSubscriptionWithThePeriod() throws Exception {
        User user = account(User.Plan.PRO, newId("sub"));
        stripeHas(user, subscription(user.getStripeSubscriptionId(), user, "active", "price_pro"));
        stripeSchedulesCancellations();

        assertThat(as(admin(), delete("/api/v1/admin/users/" + user.getId())).getStatus()).isEqualTo(204);

        verify(stripe).setCancelAtPeriodEnd(any(), eq(true));
        verify(stripe, never()).cancelNow(any());
        assertThat(reload(user).getDeletedAt()).isNotNull();
        assertThat(reload(user).getSubscriptionCancelAt()).isEqualTo(Instant.ofEpochSecond(PERIOD_END));
    }

    @Test
    void accountStaysWhenStripeCannotBeReached() throws Exception {
        User user = account(User.Plan.PRO, newId("sub"));
        when(stripe.retrieve(user.getStripeSubscriptionId())).thenThrow(new ApiConnectionException("down"));

        MockHttpServletResponse response = as(admin(), delete("/api/v1/admin/users/" + user.getId()));

        assertThat(response.getStatus()).isEqualTo(502);
        assertThat(reload(user).getDeletedAt()).isNull();
    }

    @Test
    void deletedAccountCanBeRestored() throws Exception {
        User user = deleted(account(User.Plan.FREE, null));

        assertThat(as(admin(), post("/api/v1/admin/users/" + user.getId() + "/restore")).getStatus()).isEqualTo(200);

        assertThat(reload(user).getDeletedAt()).isNull();
    }

    // ── Removing for good ────────────────────────────────────────────────────

    @Test
    void purgeNeedsADeletedAccountAndItsTypedAddress() throws Exception {
        User active = account(User.Plan.FREE, null);
        User gone = deleted(account(User.Plan.FREE, null));

        assertThat(purge(active, active.getEmail()).getStatus()).isEqualTo(409);
        assertThat(purge(gone, active.getEmail()).getStatus()).isEqualTo(400);

        assertThat(users.findById(active.getId())).isPresent();
        assertThat(users.findById(gone.getId())).isPresent();
    }

    @Test
    void purgeCancelsAtOnceAndRemovesAccountAndKey() throws Exception {
        User user = deleted(account(User.Plan.PRO, newId("sub")));
        ApiKey key = keyOf(user, ApiKey.Plan.PRO, user.getStripeSubscriptionId());
        stripeHas(user, subscription(user.getStripeSubscriptionId(), user, "active", "price_pro"));

        assertThat(purge(user, user.getEmail().toUpperCase()).getStatus()).isEqualTo(204);

        verify(stripe).cancelNow(any());
        assertThat(users.findById(user.getId())).isEmpty();
        assertThat(keys.findById(key.getKey())).isEmpty();
    }

    @Test
    void purgeKeepsEverythingWhenStripeFails() throws Exception {
        User user = deleted(account(User.Plan.PRO, newId("sub")));
        when(stripe.retrieve(user.getStripeSubscriptionId())).thenThrow(new ApiConnectionException("down"));

        assertThat(purge(user, user.getEmail()).getStatus()).isEqualTo(502);

        assertThat(users.findById(user.getId())).isPresent();
    }

    // ── Small actions ────────────────────────────────────────────────────────

    @Test
    void revokedKeyIsGone() throws Exception {
        User user = account(User.Plan.FREE, null);
        ApiKey key = keyOf(user, ApiKey.Plan.FREE, null);

        assertThat(as(admin(), delete("/api/v1/admin/users/" + user.getId() + "/api-key")).getStatus()).isEqualTo(200);

        assertThat(keys.findById(key.getKey())).isEmpty();
    }

    @Test
    void keyWithItsOwnSubscriptionIsKept() throws Exception {
        User user = account(User.Plan.FREE, null);
        ApiKey key = keyOf(user, ApiKey.Plan.PRO, newId("sub"));
        when(stripe.retrieve(key.getStripeSubscriptionId()))
                .thenReturn(subscription(key.getStripeSubscriptionId(), user, "active", "price_pro"));

        assertThat(as(admin(), delete("/api/v1/admin/users/" + user.getId() + "/api-key")).getStatus()).isEqualTo(409);

        assertThat(keys.findById(key.getKey())).isPresent();
    }

    @Test
    void quotaAndHdCreditCanBeGivenBack() throws Exception {
        User user = account(User.Plan.FREE, null);
        user.setMonthlyImageCount(50);
        user.setMonthlyUiJobCount(50);
        user.setMonthlyImageResetAt(Instant.now());
        user.setHdCreditUsedAt(Instant.now());
        users.save(user);

        User admin = admin();
        as(admin, post("/api/v1/admin/users/" + user.getId() + "/reset-usage"));
        as(admin, post("/api/v1/admin/users/" + user.getId() + "/reset-hd"));

        assertThat(reload(user).getMonthlyImageCount()).isZero();
        assertThat(reload(user).getMonthlyUiJobCount()).isZero();
        assertThat(reload(user).getHdCreditUsedAt()).isNull();
    }

    @Test
    void thePanelSeesWhetherTheHdCreditIsUsed() throws Exception {
        User used = account(User.Plan.FREE, null);
        used.setHdCreditUsedAt(Instant.now());
        users.save(used);
        User usedLongAgo = account(User.Plan.FREE, null);
        usedLongAgo.setHdCreditUsedAt(Instant.now().minus(40, ChronoUnit.DAYS));
        users.save(usedLongAgo);
        User admin = admin();

        JsonNode before = body(as(admin, get("/api/v1/admin/users/" + used.getId())));
        JsonNode renewed = body(as(admin, get("/api/v1/admin/users/" + usedLongAgo.getId())));
        JsonNode after = body(as(admin, post("/api/v1/admin/users/" + used.getId() + "/reset-hd")));

        assertThat(before.path("hdCreditAvailable").toString()).isEqualTo("false");
        assertThat(renewed.path("hdCreditAvailable").toString()).isEqualTo("true");
        assertThat(after.path("hdCreditAvailable").toString()).isEqualTo("true");
    }

    @Test
    void mailsCanBeSentAgain() throws Exception {
        when(mail.isEnabled()).thenReturn(true);
        when(mail.sendVerificationEmail(anyString(), anyString(), anyString(), anyBoolean())).thenReturn(true);
        when(mail.sendPasswordResetEmail(anyString(), anyString(), anyString())).thenReturn(true);
        User user = account(User.Plan.FREE, null);
        user.setEmailVerified(false);
        users.save(user);
        User admin = admin();

        as(admin, post("/api/v1/admin/users/" + user.getId() + "/resend-verification"));
        as(admin, post("/api/v1/admin/users/" + user.getId() + "/password-reset"));

        verify(mail).sendVerificationEmail(eq(user.getEmail()), anyString(), eq("de"), eq(false));
        verify(mail).sendPasswordResetEmail(eq(user.getEmail()), anyString(), eq("de"));
    }

    @Test
    void aMailThatDoesNotGoOutIsReported() throws Exception {
        when(mail.isEnabled()).thenReturn(true);
        User user = account(User.Plan.FREE, null);
        user.setEmailVerified(false);
        users.save(user);
        User admin = admin();

        for (String action : List.of("password-reset", "resend-verification")) {
            MockHttpServletResponse response = as(admin, post("/api/v1/admin/users/" + user.getId() + "/" + action));
            assertThat(response.getStatus()).isEqualTo(502);
            assertThat(response.getContentAsString()).contains("MAIL_FAILED");
        }
    }

    // ── Sessions ─────────────────────────────────────────────────────────────

    @Test
    void aSessionOfARemovedAccountDoesNotOpenItsSuccessor() throws Exception {
        User old = account(User.Plan.FREE, null);
        Cookie session = new Cookie("auth_token", jwtUtil.generate(old.getEmail()));
        users.delete(old);
        User successor = new User(old.getEmail(), "unused");
        successor.setCreatedAt(Instant.now().plusSeconds(5));
        users.save(successor);

        assertThat(mockMvc.perform(get("/api/v1/auth/me").cookie(session)).andReturn().getResponse().getStatus())
                .isEqualTo(401);
    }

    // ── Stripe ───────────────────────────────────────────────────────────────

    @Test
    void stripeStateIsShownAndCanBeTakenOver() throws Exception {
        User user = account(User.Plan.FREE, null);
        String sub = newId("sub");
        stripeHas(user, subscription(sub, user, "active", "price_pro"));
        User admin = admin();

        JsonNode view = body(as(admin, get("/api/v1/admin/users/" + user.getId() + "/stripe")));
        assertThat(view.get("subscriptions")).hasSize(1);
        assertThat(view.get("subscriptions").get(0).get("plan").asText()).isEqualTo("PRO");
        assertThat(view.get("subscriptions").get(0).get("url").asText())
                .isEqualTo("https://dashboard.stripe.com/test/subscriptions/" + sub);

        assertThat(as(admin, post("/api/v1/admin/users/" + user.getId() + "/stripe/apply")).getStatus()).isEqualTo(200);

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.PRO);
        assertThat(reload(user).getStripeSubscriptionId()).isEqualTo(sub);
    }

    @Test
    void takingOverWithoutASubscriptionSetsFree() throws Exception {
        User user = account(User.Plan.PRO, null);

        as(admin(), post("/api/v1/admin/users/" + user.getId() + "/stripe/apply"));

        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.FREE);
    }

    @Test
    void attentionListsAccountsThatDoNotAddUp() throws Exception {
        User lockedPayer = account(User.Plan.PRO, newId("sub"));
        lockedPayer.setLocked(true);
        users.save(lockedPayer);
        User unpaidPlan = account(User.Plan.STARTER, null);
        User mismatch = account(User.Plan.FREE, null);
        keyOf(mismatch, ApiKey.Plan.PRO, null);
        User fine = account(User.Plan.FREE, null);

        JsonNode list = body(as(admin(), get("/api/v1/admin/attention")));

        assertThat(typesFor(list, lockedPayer)).containsExactly("DISABLED_WITH_SUBSCRIPTION");
        assertThat(typesFor(list, unpaidPlan)).containsExactly("PAID_WITHOUT_SUBSCRIPTION");
        assertThat(typesFor(list, mismatch)).containsExactly("KEY_PLAN_MISMATCH");
        assertThat(typesFor(list, fine)).isEmpty();
    }

    @Test
    void comparisonFindsDoubleOverdueUnknownAndStaleSubscriptions() throws Exception {
        User twice = account(User.Plan.PRO, newId("sub"));
        User late = account(User.Plan.STARTER, newId("sub"));
        User stale = account(User.Plan.PRO, newId("sub"));
        String orphan = newId("sub");
        User stranger = new User("stranger@example.com", "unused");
        stranger.setStripeCustomerId(newId("cus"));
        when(stripe.listAll()).thenReturn(List.of(
                subscription(twice.getStripeSubscriptionId(), twice, "active", "price_pro"),
                subscription(newId("sub"), twice, "active", "price_starter"),
                subscription(late.getStripeSubscriptionId(), late, "past_due", "price_starter"),
                subscription(orphan, stranger, "active", "price_pro")));

        JsonNode list = body(as(admin(), post("/api/v1/admin/stripe/compare")));

        assertThat(typesFor(list, twice)).containsExactly("DOUBLE_SUBSCRIPTION");
        assertThat(typesFor(list, late)).containsExactly("OVERDUE");
        assertThat(typesFor(list, stale)).containsExactly("STALE_SUBSCRIPTION");
        assertThat(findingsOf(list, f -> orphan.equals(f.path("subscriptionId").asText())))
                .containsExactly("NO_ACCOUNT");
    }

    @Test
    void aKeyThatPaysForItselfIsLeftAlone() throws Exception {
        User user = account(User.Plan.FREE, null);
        ApiKey key = keyOf(user, ApiKey.Plan.PRO, newId("sub"));
        Subscription own = subscription(key.getStripeSubscriptionId(), user, "active", "price_pro");
        when(stripe.retrieve(own.getId())).thenReturn(own);
        when(stripe.listAll()).thenReturn(List.of(own));
        User admin = admin();

        assertThat(typesFor(body(as(admin, get("/api/v1/admin/attention"))), user)).isEmpty();
        assertThat(typesFor(body(as(admin, post("/api/v1/admin/stripe/compare"))), user)).isEmpty();
        assertThat(body(as(admin, get("/api/v1/admin/users/" + user.getId() + "/stripe"))).get("subscriptions"))
                .hasSize(1);

        MockHttpServletResponse response = as(admin, post("/api/v1/admin/users/" + user.getId() + "/stripe/apply"));

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("KEY_SUBSCRIPTION");
        ApiKey kept = keys.findById(key.getKey()).orElseThrow();
        assertThat(kept.getPlan()).isEqualTo(ApiKey.Plan.PRO);
        assertThat(kept.getStripeSubscriptionId()).isEqualTo(own.getId());
    }

    @Test
    void unknownPriceIsNotTakenOver() throws Exception {
        User user = account(User.Plan.STARTER, null);
        stripeHas(user, subscription(newId("sub"), user, "active", "price_from_elsewhere"));

        MockHttpServletResponse response =
                as(admin(), post("/api/v1/admin/users/" + user.getId() + "/stripe/apply"));

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(reload(user).getPlan()).isEqualTo(User.Plan.STARTER);
    }

    @Test
    void deletingAnAccountAlsoEndsTheKeysOwnSubscription() throws Exception {
        User user = account(User.Plan.FREE, null);
        ApiKey key = keyOf(user, ApiKey.Plan.PRO, newId("sub"));
        Subscription own = subscription(key.getStripeSubscriptionId(), user, "active", "price_pro");
        when(stripe.retrieve(own.getId())).thenReturn(own);

        assertThat(as(admin(), delete("/api/v1/admin/users/" + user.getId())).getStatus()).isEqualTo(204);

        verify(stripe).setCancelAtPeriodEnd(own, true);
        // Cancelled by the delete, so the records have nothing to complain about.
        assertThat(typesFor(body(as(admin(), get("/api/v1/admin/attention"))), user)).isEmpty();
    }

    @Test
    void deletingASubscriberAlsoEndsTheKeysOwnSubscription() throws Exception {
        User user = account(User.Plan.PRO, newId("sub"));
        ApiKey key = keyOf(user, ApiKey.Plan.PRO, newId("sub"));
        Subscription onAccount = subscription(user.getStripeSubscriptionId(), user, "active", "price_pro");
        Subscription own = subscription(key.getStripeSubscriptionId(), user, "active", "price_pro");
        stripeHas(user, onAccount);
        when(stripe.retrieve(own.getId())).thenReturn(own);
        stripeSchedulesCancellations();

        assertThat(as(admin(), delete("/api/v1/admin/users/" + user.getId())).getStatus()).isEqualTo(204);

        verify(stripe).setCancelAtPeriodEnd(onAccount, true);
        verify(stripe).setCancelAtPeriodEnd(own, true);
    }

    @Test
    void aSubscriptionOfTheKeyAloneIsShownAndCountsWhenLocked() throws Exception {
        User user = account(User.Plan.FREE, null);
        ApiKey key = keyOf(user, ApiKey.Plan.PRO, newId("sub"));
        user.setLocked(true);
        users.save(user);
        User admin = admin();

        assertThat(rowOf(as(admin, get("/api/v1/admin/users")), user).path("apiKeySubscriptionId").asText())
                .isEqualTo(key.getStripeSubscriptionId());
        assertThat(typesFor(body(as(admin, get("/api/v1/admin/attention"))), user))
                .containsExactly("DISABLED_WITH_SUBSCRIPTION");
    }

    @Test
    void anEndedSubscriptionOfTheKeyIsReportedAndDoesNotBlockRevoking() throws Exception {
        User user = account(User.Plan.FREE, null);
        ApiKey key = keyOf(user, ApiKey.Plan.PRO, newId("sub"));
        when(stripe.retrieve(key.getStripeSubscriptionId()))
                .thenReturn(subscription(key.getStripeSubscriptionId(), user, "canceled", "price_pro"));
        User admin = admin();

        assertThat(typesFor(body(as(admin, post("/api/v1/admin/stripe/compare"))), user))
                .containsExactly("STALE_SUBSCRIPTION");
        assertThat(as(admin, delete("/api/v1/admin/users/" + user.getId() + "/api-key")).getStatus()).isEqualTo(200);
        assertThat(keys.findById(key.getKey())).isEmpty();
    }

    // ── Operations and records ───────────────────────────────────────────────

    @Test
    void systemStatusNamesNoSecrets() throws Exception {
        MockHttpServletResponse response = as(admin(), get("/api/v1/admin/system"));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).doesNotContain("sk_test_dummy", "whsec_test", "test-jwt-secret");
        JsonNode status = body(response);
        assertThat(status.get("components").get("database").asText()).isEqualTo("up");
        assertThat(status.get("components").get("worker").asText()).isEqualTo("down");
        assertThat(status.get("components").get("redis").asText()).isEqualTo("down");
        assertThat(status.get("settings").get("stripeSecretKey").asBoolean()).isTrue();
        assertThat(status.get("yourIp").asText()).isNotBlank();
    }

    @Test
    void actionsAndImagesAreRecorded() throws Exception {
        User user = account(User.Plan.FREE, null);
        User admin = admin();
        lock(admin, user);
        long before = imagesOf(admin, "web");

        activity.countImages("web", 2);
        activity.countImages("web", 3);

        assertThat(imagesOf(admin, "web")).isEqualTo(before + 5);
        JsonNode events = body(as(admin, get("/api/v1/admin/activity"))).get("events");
        assertThat(findingsOf(events, e -> user.getId().equals(e.path("userId").asText())))
                .containsExactly("ADMIN_LOCK");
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

    private User admin() {
        User user = new User(UUID.randomUUID() + "@example.com", "unused");
        user.setAdmin(true);
        user.setEmailVerified(true);
        return users.save(user);
    }

    private User deleted(User user) {
        user.setDeletedAt(Instant.now());
        return users.save(user);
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

    private static Subscription subscription(String id, User owner, String status, String priceId) {
        return ApiResource.GSON.fromJson("""
                {"id":"%s","object":"subscription","customer":"%s","status":"%s",
                 "cancel_at_period_end":false,"current_period_end":%d,
                 "items":{"object":"list","data":[{"id":"si_%s","object":"subscription_item",
                          "price":{"id":"%s","object":"price"}}]}}
                """.formatted(id, owner.getStripeCustomerId(), status, PERIOD_END, id, priceId), Subscription.class);
    }

    private void stripeHas(User owner, Subscription subscription) throws Exception {
        when(stripe.retrieve(subscription.getId())).thenReturn(subscription);
        when(stripe.listByCustomer(owner.getStripeCustomerId())).thenReturn(List.of(subscription));
    }

    private void stripeSchedulesCancellations() throws Exception {
        when(stripe.setCancelAtPeriodEnd(any(), anyBoolean())).thenAnswer(call -> {
            Subscription subscription = call.getArgument(0);
            subscription.setCancelAtPeriodEnd(call.getArgument(1));
            return subscription;
        });
    }

    private MockHttpServletResponse as(User user, MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.cookie(new Cookie("auth_token", jwtUtil.generate(user.getEmail()))))
                .andReturn().getResponse();
    }

    private MockHttpServletResponse plan(User user, String plan) throws Exception {
        return as(admin(), patch("/api/v1/admin/users/" + user.getId() + "/plan")
                .contentType(MediaType.APPLICATION_JSON).content("{\"plan\":\"" + plan + "\"}"));
    }

    private MockHttpServletResponse lock(User user) throws Exception {
        return lock(admin(), user);
    }

    private MockHttpServletResponse lock(User admin, User user) throws Exception {
        return as(admin, patch("/api/v1/admin/users/" + user.getId() + "/lock")
                .contentType(MediaType.APPLICATION_JSON).content("{\"locked\":true}"));
    }

    private MockHttpServletResponse purge(User user, String typedEmail) throws Exception {
        return as(admin(), delete("/api/v1/admin/users/" + user.getId() + "/permanent")
                .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"" + typedEmail + "\"}"));
    }

    private JsonNode body(MockHttpServletResponse response) throws Exception {
        return json.readTree(response.getContentAsByteArray());
    }

    private JsonNode rowOf(MockHttpServletResponse response, User user) throws Exception {
        for (JsonNode row : body(response)) {
            if (user.getId().equals(row.get("id").asText())) return row;
        }
        throw new AssertionError("no row for " + user.getId());
    }

    private static List<String> findingsOf(JsonNode list, java.util.function.Predicate<JsonNode> wanted) {
        List<String> types = new ArrayList<>();
        list.forEach(entry -> {
            if (wanted.test(entry)) types.add(entry.get("type").asText());
        });
        return types;
    }

    private static List<String> typesFor(JsonNode list, User user) {
        return findingsOf(list, f -> user.getId().equals(f.path("userId").asText()));
    }

    private long imagesOf(User admin, String source) throws Exception {
        long sum = 0;
        for (JsonNode day : body(as(admin, get("/api/v1/admin/activity"))).get("days")) {
            if (source.equals(day.get("source").asText())) sum += day.get("images").asLong();
        }
        return sum;
    }
}
