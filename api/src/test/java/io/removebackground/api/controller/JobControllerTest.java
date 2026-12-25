package io.removebackground.api.controller;

import io.removebackground.api.model.Job;
import io.removebackground.api.model.User;
import io.removebackground.api.service.ClientIpService;
import io.removebackground.api.service.IpRateLimitService;
import io.removebackground.api.service.JobService;
import io.removebackground.api.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Regression tests for the job-access IDOR fix: a job's read/download endpoints
 * must reject a caller who isn't the job's owner, while still allowing anyone to
 * read a job created anonymously (ownerEmail == null) — the intentional
 * "share link" behavior already used by deleteJob.
 */
class JobControllerTest {

    private final JobService jobService = mock(JobService.class);
    private final UserService userService = mock(UserService.class);
    private final IpRateLimitService ipRateLimitService = mock(IpRateLimitService.class);
    private final ClientIpService clientIpService = mock(ClientIpService.class);

    private final JobController controller =
            new JobController(jobService, userService, ipRateLimitService, clientIpService,
                    mock(io.removebackground.api.admin.ActivityLog.class));

    private static Authentication authAs(String email) {
        Authentication auth = mock(Authentication.class);
        when(auth.getName()).thenReturn(email);
        return auth;
    }

    private static Job ownedJob() {
        return new Job("job-1", List.of(), "free", 2, "owner@example.com");
    }

    private static Job anonymousJob() {
        return new Job("job-2", List.of(), "free", 3, null);
    }

    // ── GET /jobs/{id} ──────────────────────────────────────────────────────

    @Test
    void getJob_ownerCanRead() {
        when(jobService.getJob("job-1")).thenReturn(Optional.of(ownedJob()));
        ResponseEntity<?> res = controller.getJob("job-1", authAs("owner@example.com"));
        assertEquals(200, res.getStatusCode().value());
    }

    @Test
    void getJob_otherUserForbidden() {
        when(jobService.getJob("job-1")).thenReturn(Optional.of(ownedJob()));
        ResponseEntity<?> res = controller.getJob("job-1", authAs("someone-else@example.com"));
        assertEquals(403, res.getStatusCode().value());
    }

    @Test
    void getJob_anonymousCallerForbiddenOnOwnedJob() {
        when(jobService.getJob("job-1")).thenReturn(Optional.of(ownedJob()));
        ResponseEntity<?> res = controller.getJob("job-1", null);
        assertEquals(403, res.getStatusCode().value());
    }

    @Test
    void getJob_anonymousJobReadableByAnyone() {
        when(jobService.getJob("job-2")).thenReturn(Optional.of(anonymousJob()));
        ResponseEntity<?> res = controller.getJob("job-2", null);
        assertEquals(200, res.getStatusCode().value());
    }

    @Test
    void getJob_unknownJobIsNotFound() {
        when(jobService.getJob("missing")).thenReturn(Optional.empty());
        ResponseEntity<?> res = controller.getJob("missing", authAs("owner@example.com"));
        assertEquals(404, res.getStatusCode().value());
    }

    // ── GET /jobs/{id}/files/{fileId} ───────────────────────────────────────

    @Test
    void downloadFile_otherUserForbidden() throws Exception {
        when(jobService.getJob("job-1")).thenReturn(Optional.of(ownedJob()));
        ResponseEntity<byte[]> res = controller.downloadFile("job-1", "file-1", authAs("someone-else@example.com"));
        assertEquals(403, res.getStatusCode().value());
    }

    @Test
    void downloadFile_unknownJobIsNotFound() throws Exception {
        when(jobService.getJob("missing")).thenReturn(Optional.empty());
        ResponseEntity<byte[]> res = controller.downloadFile("missing", "file-1", authAs("owner@example.com"));
        assertEquals(404, res.getStatusCode().value());
    }

    // ── GET /jobs/{id}/files/{fileId}/input ─────────────────────────────────

    @Test
    void downloadInputFile_otherUserForbidden() {
        when(jobService.getJob("job-1")).thenReturn(Optional.of(ownedJob()));
        ResponseEntity<byte[]> res = controller.downloadInputFile("job-1", "file-1", authAs("someone-else@example.com"));
        assertEquals(403, res.getStatusCode().value());
    }

    @Test
    void downloadInputFile_anonymousJobReadableByAnyone() {
        when(jobService.getJob("job-2")).thenReturn(Optional.of(anonymousJob()));
        when(jobService.getInputPath("job-2", "file-1")).thenReturn(Optional.empty());
        // Ownership check passes (anonymous job); falls through to a 404 from the
        // (empty) input-path lookup, not a 403 — proves the access check isn't blocking it.
        ResponseEntity<byte[]> res = controller.downloadInputFile("job-2", "file-1", null);
        assertEquals(404, res.getStatusCode().value());
    }

    // ── GET /jobs/{id}/archive ──────────────────────────────────────────────

    @Test
    void downloadArchive_otherUserForbidden() {
        when(jobService.getJob("job-1")).thenReturn(Optional.of(ownedJob()));
        var res = controller.downloadArchive("job-1", authAs("someone-else@example.com"));
        assertEquals(403, res.getStatusCode().value());
    }

    // ── POST /jobs/{id}/files/{fileId}/hd ────────────────────────────────────

    @Test
    void downloadFileHd_otherUserForbidden() {
        when(userService.findByEmail("someone-else@example.com"))
                .thenReturn(Optional.of(new User("someone-else@example.com", "hash")));
        when(jobService.getJob("job-1")).thenReturn(Optional.of(ownedJob()));

        var deferred = controller.downloadFileHd("job-1", "file-1", authAs("someone-else@example.com"));

        ResponseEntity<?> result = (ResponseEntity<?>) deferred.getResult();
        assertEquals(403, result.getStatusCode().value());
    }

    @Test
    void downloadFileHd_unknownJobIsNotFound() {
        when(userService.findByEmail("owner@example.com"))
                .thenReturn(Optional.of(new User("owner@example.com", "hash")));
        when(jobService.getJob("missing")).thenReturn(Optional.empty());

        var deferred = controller.downloadFileHd("missing", "file-1", authAs("owner@example.com"));

        ResponseEntity<?> result = (ResponseEntity<?>) deferred.getResult();
        assertEquals(404, result.getStatusCode().value());
    }
}
