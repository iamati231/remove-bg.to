package io.removebackground.api.admin;

import com.stripe.exception.StripeException;
import io.removebackground.api.model.User;
import io.removebackground.api.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Admin-only endpoints — access requires ROLE_ADMIN (user.admin = true).
 *
 * GET    /users, /users/{id}                  accounts
 * PATCH  /users/{id}/plan, /lock              change plan, lock or unlock
 * DELETE /users/{id}                          soft-delete; POST /restore undoes it
 * DELETE /users/{id}/permanent                remove a deleted account for good
 * POST   /users/{id}/reset-usage, /reset-hd, /resend-verification, /password-reset
 * DELETE /users/{id}/api-key                  revoke the API key
 * GET    /users/{id}/stripe                   live subscription state; POST /stripe/apply takes it over
 * GET    /attention, POST /stripe/compare     what does not add up
 * GET    /system, /activity                   operations and records
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final AdminStripeService stripeService;
    private final AdminSystemService systemService;
    private final ActivityLog activityLog;
    private final UserRepository userRepository;

    @GetMapping("/users")
    public List<AdminUserDto> listUsers() {
        return adminService.findAllUsers();
    }

    @GetMapping("/users/{id}")
    public ResponseEntity<AdminUserDto> getUser(@PathVariable String id) {
        return adminService.findUserById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PatchMapping("/users/{id}/plan")
    public AdminUserDto changePlan(@PathVariable String id, @RequestBody Map<String, String> body,
                                   Authentication auth) {
        User.Plan plan;
        try {
            plan = User.Plan.valueOf(body.getOrDefault("plan", ""));
        } catch (IllegalArgumentException e) {
            throw new Refused(HttpStatus.BAD_REQUEST, "UNKNOWN_PLAN");
        }
        adminService.changePlan(id, plan);
        return done("ADMIN_PLAN", id, auth);
    }

    @PatchMapping("/users/{id}/lock")
    public AdminUserDto setLocked(@PathVariable String id, @RequestBody Map<String, Object> body,
                                  Authentication auth) {
        boolean locked = Boolean.TRUE.equals(body.get("locked"));
        String reason = body.get("reason") instanceof String text && !text.isBlank() ? text : null;
        adminService.setLocked(id, locked, reason);
        return done(locked ? "ADMIN_LOCK" : "ADMIN_UNLOCK", id, auth);
    }

    @DeleteMapping("/users/{id}")
    public ResponseEntity<Void> deleteUser(@PathVariable String id, Authentication auth) throws StripeException {
        adminService.softDelete(id);
        record("ADMIN_DELETE", id, auth);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/users/{id}/restore")
    public AdminUserDto restore(@PathVariable String id, Authentication auth) {
        adminService.restore(id);
        return done("ADMIN_RESTORE", id, auth);
    }

    @DeleteMapping("/users/{id}/permanent")
    public ResponseEntity<Void> purge(@PathVariable String id, @RequestBody Map<String, String> body,
                                      Authentication auth) throws StripeException {
        adminService.purge(id, body.getOrDefault("email", ""));
        record("ADMIN_PURGE", id, auth);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/users/{id}/reset-usage")
    public AdminUserDto resetUsage(@PathVariable String id, Authentication auth) {
        adminService.resetUsage(id);
        return done("ADMIN_RESET_USAGE", id, auth);
    }

    @PostMapping("/users/{id}/reset-hd")
    public AdminUserDto resetHdCredit(@PathVariable String id, Authentication auth) {
        adminService.resetHdCredit(id);
        return done("ADMIN_RESET_HD", id, auth);
    }

    @PostMapping("/users/{id}/resend-verification")
    public AdminUserDto resendVerification(@PathVariable String id, Authentication auth) {
        adminService.resendVerification(id);
        return done("ADMIN_MAIL_VERIFY", id, auth);
    }

    @PostMapping("/users/{id}/password-reset")
    public AdminUserDto passwordReset(@PathVariable String id, Authentication auth) {
        adminService.sendPasswordReset(id);
        return done("ADMIN_MAIL_RESET", id, auth);
    }

    @DeleteMapping("/users/{id}/api-key")
    public AdminUserDto revokeApiKey(@PathVariable String id, Authentication auth) throws StripeException {
        adminService.revokeApiKey(id);
        return done("ADMIN_KEY_REVOKE", id, auth);
    }

    @GetMapping("/users/{id}/stripe")
    public AdminStripeService.StripeView stripeState(@PathVariable String id) throws StripeException {
        return stripeService.view(adminService.require(id));
    }

    @PostMapping("/users/{id}/stripe/apply")
    public AdminUserDto applyStripeState(@PathVariable String id, Authentication auth) throws StripeException {
        stripeService.apply(adminService.require(id));
        return done("ADMIN_STRIPE_APPLY", id, auth);
    }

    @GetMapping("/attention")
    public List<Finding> attention() {
        return adminService.attention();
    }

    @PostMapping("/stripe/compare")
    public List<Finding> compareWithStripe() throws StripeException {
        return stripeService.compare();
    }

    @GetMapping("/system")
    public Map<String, Object> system(HttpServletRequest request) {
        return systemService.status(request);
    }

    @GetMapping("/activity")
    public Map<String, Object> activity() {
        return Map.of("events", activityLog.recentEvents(), "days", activityLog.lastDays(30));
    }

    private AdminUserDto done(String type, String userId, Authentication auth) {
        record(type, userId, auth);
        return adminService.findUserById(userId)
                .orElseThrow(() -> new Refused(HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    private void record(String type, String userId, Authentication auth) {
        String actorId = null;
        try {
            actorId = userRepository.findByEmailIgnoreCase(auth.getName()).map(User::getId).orElse(null);
        } catch (RuntimeException e) {
            // The action is done by now: a failed lookup for the log must not report it as failed.
            log.warn("Could not look up the acting admin: {}", e.getMessage());
        }
        activityLog.add(type, "ok", userId, actorId);
    }

    @ExceptionHandler(Refused.class)
    ResponseEntity<Map<String, String>> refused(Refused e) {
        return ResponseEntity.status(e.status).body(Map.of("error", e.getMessage()));
    }

    @ExceptionHandler(StripeException.class)
    ResponseEntity<Map<String, String>> stripeFailed(StripeException e) {
        log.warn("Stripe call from the admin panel failed: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("error", "STRIPE_ERROR"));
    }
}
