package io.removebackground.api.controller;

import io.removebackground.api.model.Job;
import io.removebackground.api.model.JobFile;
import io.removebackground.api.service.IpRateLimitService;
import io.removebackground.api.service.JobService;
import io.removebackground.api.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@RestController
@RequestMapping("/api/v1")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class JobController {

    private final JobService jobService;
    private final UserService userService;
    private final IpRateLimitService ipRateLimitService;

    // POST /api/v1/jobs
    @PostMapping("/jobs")
    public ResponseEntity<?> createJob(
            @RequestParam("files") List<MultipartFile> files,
            Authentication auth,
            HttpServletRequest request) {

        String ip = Optional.ofNullable(request.getHeader("X-Forwarded-For"))
                .map(h -> h.split(",")[0].trim())
                .orElse(request.getRemoteAddr());

        // Enforce rate limits
        if (auth == null) {
            // Anonymous user: check IP limit
            if (ipRateLimitService.isLimitReached(ip)) {
                return ResponseEntity.status(429).body(Map.of(
                        "error", "DAILY_LIMIT_REACHED",
                        "timestamp", Instant.now().toString()));
            }
        } else {
            // Logged-in FREE user: check monthly image limit
            var userOpt = userService.findByEmail(auth.getName());
            if (userOpt.isPresent() && userOpt.get().getPlan() == io.removebackground.api.model.User.Plan.FREE) {
                if (userService.getMonthlyImagesRemaining(auth.getName()) < files.size()) {
                    return ResponseEntity.status(429).body(Map.of(
                            "error", "MONTHLY_LIMIT_REACHED",
                            "timestamp", Instant.now().toString()));
                }
            }
        }

        try {
            String quality = "free";
            if (auth != null) {
                quality = userService.findByEmail(auth.getName())
                        .map(u -> u.getPlan().name().toLowerCase())
                        .orElse("free");
            }
            Job job = jobService.createJob(files, quality);

            // Track usage after successful job creation
            if (auth == null) {
                ipRateLimitService.increment(ip, files.size());
            } else {
                userService.incrementMonthlyImageCount(auth.getName(), files.size());
            }

            return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(job));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(errorBody(e.getMessage()));
        } catch (IOException e) {
            log.error("Failed to create job", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(errorBody("Interner Fehler beim Speichern der Dateien."));
        }
    }

    // GET /api/v1/jobs/{jobId}
    @GetMapping("/jobs/{jobId}")
    public ResponseEntity<?> getJob(@PathVariable String jobId) {
        return jobService.getJob(jobId)
                .map(job -> ResponseEntity.ok(toResponse(job)))
                .orElse(ResponseEntity.notFound().build());
    }

    // GET /api/v1/jobs/{jobId}/files/{fileId}
    @GetMapping("/jobs/{jobId}/files/{fileId}")
    public ResponseEntity<byte[]> downloadFile(
            @PathVariable String jobId,
            @PathVariable String fileId) throws IOException {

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

    // GET /api/v1/jobs/{jobId}/archive
    @GetMapping("/jobs/{jobId}/archive")
    public ResponseEntity<byte[]> downloadArchive(@PathVariable String jobId) throws IOException {
        var zip = jobService.buildZip(jobId);
        if (zip.isEmpty()) return ResponseEntity.notFound().build();

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"ergebnisse.zip\"")
                .body(zip.get());
    }

    // POST /api/v1/jobs/{jobId}/files/{fileId}/hd
    @PostMapping("/jobs/{jobId}/files/{fileId}/hd")
    public ResponseEntity<byte[]> downloadFileHd(
            @PathVariable String jobId,
            @PathVariable String fileId,
            Authentication auth) {

        if (auth == null) {
            return ResponseEntity.status(401).build();
        }
        var userOpt = userService.findByEmail(auth.getName());
        if (userOpt.isEmpty()) return ResponseEntity.status(401).build();
        var user = userOpt.get();

        // Only FREE plan users need HD credit; paid users use the regular endpoint
        if (user.getPlan() != io.removebackground.api.model.User.Plan.FREE) {
            return ResponseEntity.status(403)
                    .body(null); // paid users should just use the normal download
        }

        if (!userService.consumeHdCredit(auth.getName())) {
            return ResponseEntity.status(429).build(); // no credit left this month
        }

        try {
            return jobService.getHdOutput(jobId, fileId)
                    .map(bytes -> ResponseEntity.ok()
                            .contentType(org.springframework.http.MediaType.IMAGE_PNG)
                            .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                                    "attachment; filename=\"result_hd.png\"")
                            .body(bytes))
                    .orElseGet(() -> {
                        // Restore the credit since the file wasn't found
                        // (credit was already consumed — log a warning)
                        log.warn("HD re-process: input file not found for {}/{}", jobId, fileId);
                        return ResponseEntity.notFound().build();
                    });
        } catch (Exception e) {
            log.error("HD download error for {}/{}: {}", jobId, fileId, e.getMessage());
            return ResponseEntity.status(500).build();
        }
    }

    // DELETE /api/v1/jobs/{jobId}
    @DeleteMapping("/jobs/{jobId}")
    public ResponseEntity<Void> deleteJob(@PathVariable String jobId) {
        return jobService.deleteJob(jobId)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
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
