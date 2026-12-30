package io.removebackground.api.controller;

import io.removebackground.api.model.Job;
import io.removebackground.api.model.User;
import io.removebackground.api.service.ClientIpService;
import io.removebackground.api.service.IpRateLimitService;
import io.removebackground.api.service.JobService;
import io.removebackground.api.service.UserService;
import io.removebackground.api.util.ImageCheck;
import io.removebackground.api.util.UrlFetchUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class JobController {

    private final JobService jobService;
    private final UserService userService;
    private final IpRateLimitService ipRateLimitService;
    private final ClientIpService clientIpService;
    private final io.removebackground.api.admin.ActivityLog activityLog;

    @org.springframework.beans.factory.annotation.Autowired
    @org.springframework.beans.factory.annotation.Qualifier("jobExecutor")
    private java.util.concurrent.Executor jobExecutor;

    // POST /api/v1/jobs
    @PostMapping("/jobs")
    public ResponseEntity<?> createJob(
            @RequestParam("files") List<MultipartFile> files,
            Authentication auth,
            HttpServletRequest request) {

        String ip = clientIpService.resolve(request);

        // Enforce rate limits
        if (auth == null) {
            // Anonymous user: FREE plan rules — max 1 file per job
            if (files.size() > 1) {
                return ResponseEntity.badRequest().body(Map.of(
                        "error", "MAX_FILES_PER_JOB_EXCEEDED",
                        "limit", 1,
                        "plan",  "FREE"));
            }
            if (ipRateLimitService.isLimitReached(ip)) {
                return ResponseEntity.status(429).body(Map.of(
                        "error", "DAILY_LIMIT_REACHED",
                        "timestamp", Instant.now().toString()));
            }
        } else {
            // Logged-in user: enforce max files per job and monthly request limit
            var userOpt = userService.findByEmail(auth.getName());
            if (userOpt.isPresent()) {
                var u = userOpt.get();
                int maxFiles = u.getPlan().maxFilesPerJob();
                if (files.size() > maxFiles) {
                    return ResponseEntity.badRequest().body(Map.of(
                            "error", "MAX_FILES_PER_JOB_EXCEEDED",
                            "limit", maxFiles,
                            "plan",  u.getPlan().name()));
                }
                if (userService.getMonthlyImagesRemaining(auth.getName()) <= 0) {
                    return ResponseEntity.status(429).body(Map.of(
                            "error", "MONTHLY_LIMIT_REACHED",
                            "timestamp", Instant.now().toString()));
                }
            }
        }

        try {
            // Map plan → worker quality: FREE → "free", STARTER/PRO → "pro"
            // The worker only distinguishes free (compressed 1500px) vs pro (full 4096px).
            // STARTER is a paid plan and should receive full-quality output.
            // The upload size limit follows the plan, not this quality.
            User.Plan plan = auth == null ? User.Plan.FREE
                    : userService.findByEmail(auth.getName()).map(User::getPlan).orElse(User.Plan.FREE);
            String quality = plan == User.Plan.FREE ? "free" : "pro";
            String ownerEmail = auth != null ? auth.getName() : null;
            Job job = jobService.createJob(files, quality, plan.maxFileSizeBytes(), ownerEmail);

            // Track usage after successful job creation
            if (auth == null) {
                ipRateLimitService.increment(ip, files.size());
            } else {
                userService.incrementMonthlyImageCount(auth.getName(), files.size(), "UI");
            }
            activityLog.countImages(auth == null ? "guest" : "web", files.size());

            return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(job));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(errorBody(e.getMessage()));
        } catch (IOException e) {
            log.error("Failed to create job", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(errorBody("FILE_SAVE_ERROR"));
        }
    }

    /**
     * Returns the job if it exists and is readable by the caller (anonymous jobs are
     * readable by anyone — the intentional share-link pattern also used by deleteJob;
     * owned jobs require the requester to be authenticated as that same owner).
     */
    private Optional<ResponseEntity<Void>> checkReadAccess(String jobId, Authentication auth) {
        Optional<Job> jobOpt = jobService.getJob(jobId);
        if (jobOpt.isEmpty()) {
            return Optional.of(ResponseEntity.notFound().build());
        }
        String requestingEmail = auth != null ? auth.getName() : null;
        if (!jobOpt.get().isOwnedBy(requestingEmail)) {
            return Optional.of(ResponseEntity.status(HttpStatus.FORBIDDEN).build());
        }
        return Optional.empty();
    }

    // GET /api/v1/jobs/{jobId}
    @GetMapping("/jobs/{jobId}")
    public ResponseEntity<?> getJob(@PathVariable String jobId, Authentication auth) {
        Optional<Job> jobOpt = jobService.getJob(jobId);
        if (jobOpt.isEmpty()) return ResponseEntity.notFound().build();
        Job job = jobOpt.get();
        if (!job.isOwnedBy(auth != null ? auth.getName() : null)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok(toResponse(job));
    }

    // GET /api/v1/jobs/{jobId}/files/{fileId}
    @GetMapping("/jobs/{jobId}/files/{fileId}")
    public ResponseEntity<byte[]> downloadFile(
            @PathVariable String jobId,
            @PathVariable String fileId,
            Authentication auth) throws IOException {

        var denied = checkReadAccess(jobId, auth);
        if (denied.isPresent()) return ResponseEntity.status(denied.get().getStatusCode()).build();

        return jobService.getOutputPath(jobId, fileId)
                .map(path -> {
                    try {
                        byte[] bytes = Files.readAllBytes(path);
                        return ResponseEntity.ok()
                                .contentType(MediaType.IMAGE_PNG)
                                .header(HttpHeaders.CONTENT_DISPOSITION,
                                        "attachment; filename=\"result.png\"")
                                .body(bytes);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // GET /api/v1/jobs/{jobId}/files/{fileId}/input
    @GetMapping("/jobs/{jobId}/files/{fileId}/input")
    public ResponseEntity<byte[]> downloadInputFile(
            @PathVariable String jobId,
            @PathVariable String fileId,
            Authentication auth) {

        var denied = checkReadAccess(jobId, auth);
        if (denied.isPresent()) return ResponseEntity.status(denied.get().getStatusCode()).build();

        return jobService.getInputPath(jobId, fileId)
                .map(path -> {
                    try {
                        byte[] bytes = Files.readAllBytes(path);
                        String filename = path.getFileName().toString();
                        String ct = filename.endsWith(".png") ? "image/png"
                                  : filename.endsWith(".webp") ? "image/webp"
                                  : "image/jpeg";
                        return ResponseEntity.ok()
                                .contentType(MediaType.parseMediaType(ct))
                                .body(bytes);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                })
                .orElse(ResponseEntity.notFound().build());
    }

    // GET /api/v1/jobs/{jobId}/archive
    @GetMapping("/jobs/{jobId}/archive")
    public ResponseEntity<org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody>
            downloadArchive(@PathVariable String jobId, Authentication auth) {

        var denied = checkReadAccess(jobId, auth);
        if (denied.isPresent()) return ResponseEntity.status(denied.get().getStatusCode()).build();

        if (jobService.getZipFiles(jobId).isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody body =
                out -> jobService.streamZip(jobId, out);

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ergebnisse.zip\"")
                .body(body);
    }

    // POST /api/v1/jobs/{jobId}/files/{fileId}/hd
    @PostMapping("/jobs/{jobId}/files/{fileId}/hd")
    public DeferredResult<ResponseEntity<byte[]>> downloadFileHd(
            @PathVariable String jobId,
            @PathVariable String fileId,
            Authentication auth) {

        // 130 s timeout — slightly above worker's 120 s read timeout
        DeferredResult<ResponseEntity<byte[]>> deferred = new DeferredResult<>(130_000L,
                ResponseEntity.status(504).<byte[]>build());

        if (auth == null) {
            deferred.setResult(ResponseEntity.status(401).build());
            return deferred;
        }
        var userOpt = userService.findByEmail(auth.getName());
        if (userOpt.isEmpty()) {
            deferred.setResult(ResponseEntity.status(401).build());
            return deferred;
        }
        var user = userOpt.get();

        var jobOpt = jobService.getJob(jobId);
        if (jobOpt.isEmpty()) {
            deferred.setResult(ResponseEntity.notFound().build());
            return deferred;
        }
        if (!jobOpt.get().isOwnedBy(auth.getName())) {
            deferred.setResult(ResponseEntity.status(HttpStatus.FORBIDDEN).build());
            return deferred;
        }

        // Only FREE plan users need HD credit; paid users use the regular endpoint
        if (user.getPlan() != io.removebackground.api.model.User.Plan.FREE) {
            deferred.setResult(ResponseEntity.status(403).build());
            return deferred;
        }

        var file = jobService.getJobFile(jobId, fileId).orElse(null);
        if (file == null) {
            deferred.setResult(ResponseEntity.notFound().build());
            return deferred;
        }
        // Ask for the credit first, then for the mark: the mark is set before the charge, so a
        // retry that finds the credit gone also sees that this file is the one it was spent on.
        if (!userService.isHdCreditAvailable(auth.getName()) && !file.isHdPaid()) {
            deferred.setResult(ResponseEntity.status(429).build());
            return deferred;
        }

        // Offload the heavy worker call to the priority executor (PRO = 0 = highest priority).
        // Tomcat thread is freed immediately after this submit.
        jobExecutor.execute(new io.removebackground.api.config.PriorityRunnable(0, () -> {
            // One at a time per file: a retry that arrives while the first attempt still runs
            // waits for it, so the file is rendered and charged once.
            // shortcut: the mark lives with the in-memory job (30 min after upload, gone on a
            // restart); store it once jobs are stored.
            synchronized (file) {
                try {
                    var result = jobService.getHdOutput(jobId, fileId);
                    if (result.isEmpty()) {
                        log.warn("HD re-process: input file not found for {}/{}", jobId, fileId);
                        deferred.setResult(ResponseEntity.notFound().build());
                        return;
                    }
                    // Consume credit only after confirmed output is available, once per file.
                    boolean charged = false;
                    if (!file.isHdPaid()) {
                        file.setHdPaid(true);
                        try {
                            charged = userService.consumeHdCredit(auth.getName());
                        } finally {
                            if (!charged) file.setHdPaid(false);
                        }
                        if (!charged) {
                            deferred.setResult(ResponseEntity.status(429).build());
                            return;
                        }
                    }
                    boolean handedOver = deferred.setResult(ResponseEntity.ok()
                            .contentType(MediaType.IMAGE_PNG)
                            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"result_hd.png\"")
                            .body(result.get()));
                    // false: the request already ended (timeout or error), so nobody gets this file.
                    if (!handedOver && charged) {
                        userService.refundHdCredit(auth.getName());
                        file.setHdPaid(false);
                    }
                } catch (Exception e) {
                    log.error("HD download error for {}/{}", jobId, fileId, e);
                    deferred.setResult(ResponseEntity.status(500).build());
                }
            }
        }));

        return deferred;
    }

    // DELETE /api/v1/jobs/{jobId}
    @DeleteMapping("/jobs/{jobId}")
    public ResponseEntity<Void> deleteJob(@PathVariable String jobId, Authentication auth) {
        String requestingEmail = auth != null ? auth.getName() : null;
        return switch (jobService.deleteJob(jobId, requestingEmail)) {
            case DELETED   -> ResponseEntity.noContent().build();
            case NOT_FOUND -> ResponseEntity.notFound().build();
            case FORBIDDEN -> ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        };
    }

    // POST /api/v1/jobs/from-url
    @PostMapping("/jobs/from-url")
    public ResponseEntity<?> createJobFromUrl(
            @RequestBody Map<String, String> body,
            Authentication auth,
            HttpServletRequest request) {

        String imageUrl = body.get("url");
        if (imageUrl == null || imageUrl.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "MISSING_URL"));
        }
        if (!imageUrl.startsWith("http://") && !imageUrl.startsWith("https://")) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_URL"));
        }

        String ip = clientIpService.resolve(request);

        // Enforce rate limits (same rules as file upload)
        if (auth == null) {
            if (ipRateLimitService.isLimitReached(ip)) {
                return ResponseEntity.status(429).body(Map.of(
                        "error", "DAILY_LIMIT_REACHED",
                        "timestamp", Instant.now().toString()));
            }
        } else {
            if (userService.getMonthlyImagesRemaining(auth.getName()) <= 0) {
                return ResponseEntity.status(429).body(Map.of(
                        "error", "MONTHLY_LIMIT_REACHED",
                        "timestamp", Instant.now().toString()));
            }
        }

        // Determine quality and max size by plan
        String quality = "free";
        long maxBytes = 5L * 1024 * 1024;
        if (auth != null) {
            var userOpt = userService.findByEmail(auth.getName());
            if (userOpt.isPresent()) {
                var u = userOpt.get();
                quality  = u.getPlan() == io.removebackground.api.model.User.Plan.FREE ? "free" : "pro";
                maxBytes = switch (u.getPlan()) {
                    case PRO     -> 50L * 1024 * 1024;
                    case STARTER -> 15L * 1024 * 1024;
                    default      ->  5L * 1024 * 1024;
                };
            }
        }

        // Fetch URL (SSRF-safe)
        byte[] imageBytes;
        try {
            imageBytes = UrlFetchUtil.fetch(imageUrl, maxBytes);
        } catch (SecurityException e) {
            log.warn("SSRF attempt blocked for URL: {}", imageUrl);
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_URL"));
        } catch (IOException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "URL_FETCH_FAILED"));
        }

        if (imageBytes.length > maxBytes) {
            return ResponseEntity.badRequest().body(Map.of("error", "FILE_TOO_LARGE"));
        }

        // Validate it's a readable image
        try {
            var check = ImageCheck.check(imageBytes);
            if (check != ImageCheck.Result.OK) {
                return ResponseEntity.badRequest().body(Map.of("error",
                        check == ImageCheck.Result.TOO_LARGE ? "IMAGE_TOO_LARGE" : "INVALID_IMAGE"));
            }
        } catch (IOException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "INVALID_IMAGE"));
        }

        // Extract filename from URL path
        String filename;
        try {
            java.net.URL parsed = new java.net.URL(imageUrl);
            String path = parsed.getPath();
            filename = path.substring(path.lastIndexOf('/') + 1);
            if (filename.isBlank()) filename = "image.jpg";
        } catch (Exception e) {
            filename = "image.jpg";
        }

        try {
            String ownerEmail = auth != null ? auth.getName() : null;
            Job job = jobService.createJobFromBytes(imageBytes, filename, quality, ownerEmail);

            if (auth == null) {
                ipRateLimitService.increment(ip, 1);
            } else {
                userService.incrementMonthlyImageCount(auth.getName(), 1, "UI");
            }
            activityLog.countImages(auth == null ? "guest" : "web", 1);

            return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(job));
        } catch (IOException e) {
            log.error("Failed to create URL job", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(errorBody("FILE_SAVE_ERROR"));
        }
    }

    // -------------------------------------------------------------------------
    // Response mapping
    // -------------------------------------------------------------------------

    private Map<String, Object> toResponse(Job job) {
        List<Map<String, Object>> fileList = job.getFiles().stream()
                .map(f -> {
                    var m = new java.util.LinkedHashMap<String, Object>();
                    m.put("id", f.getId());
                    m.put("originalName", f.getOriginalName());
                    m.put("size", f.getSize());
                    m.put("status", f.getStatus().toLower());
                    if (f.getErrorMessage() != null) m.put("errorMessage", f.getErrorMessage());
                    return (Map<String, Object>) m;
                })
                .toList();

        return Map.of(
                "id", job.getId(),
                "createdAt", job.getCreatedAt().toString(),
                "files", fileList
        );
    }

    private Map<String, String> errorBody(String message) {
        return Map.of("error", message, "timestamp", Instant.now().toString());
    }
}
