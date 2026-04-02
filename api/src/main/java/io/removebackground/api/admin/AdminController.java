package io.removebackground.api.admin;

import io.removebackground.api.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Admin-only endpoints — access requires ROLE_ADMIN (user.admin = true).
 *
 * GET    /api/v1/admin/users              — all users (newest first)
 * GET    /api/v1/admin/users/{id}         — single user by internal ID
 * PATCH  /api/v1/admin/users/{id}/plan    — change plan: { "plan": "FREE|STARTER|PRO" }
 * PATCH  /api/v1/admin/users/{id}/lock    — lock/unlock:  { "locked": true, "reason": "…" }
 * DELETE /api/v1/admin/users/{id}         — soft-delete account
 */
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;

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

    /** Changes the user's plan immediately. */
    @PatchMapping("/users/{id}/plan")
    public ResponseEntity<AdminUserDto> changePlan(
            @PathVariable String id,
            @RequestBody Map<String, String> body) {

        User.Plan plan;
        try {
            plan = User.Plan.valueOf(body.getOrDefault("plan", ""));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
        if (!adminService.changePlan(id, plan)) return ResponseEntity.notFound().build();
        return adminService.findUserById(id).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    /** Locks or unlocks the account. */
    @PatchMapping("/users/{id}/lock")
    public ResponseEntity<AdminUserDto> setLocked(
            @PathVariable String id,
            @RequestBody Map<String, Object> body) {

        boolean locked = Boolean.TRUE.equals(body.get("locked"));
        String reason  = body.containsKey("reason") ? String.valueOf(body.get("reason")) : null;
        if (!adminService.setLocked(id, locked, reason)) return ResponseEntity.notFound().build();
        return adminService.findUserById(id).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    /** Soft-deletes the account (sets deletedAt, does not remove the row). */
    @DeleteMapping("/users/{id}")
    public ResponseEntity<Void> deleteUser(@PathVariable String id) {
        if (!adminService.softDelete(id)) return ResponseEntity.notFound().build();
        return ResponseEntity.noContent().build();
    }
}
