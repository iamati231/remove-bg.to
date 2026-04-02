package io.removebackground.api.controller;

import io.removebackground.api.model.ApiKey;
import io.removebackground.api.service.ApiKeyService;
import io.removebackground.api.service.WorkerClient;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Programmatic API (v2) – requires a valid API key.
 *
 * POST /api/v2/remove-background   (canonical)
 * POST /api/v2/process             (legacy alias)
 *   Header:  Authorization: Bearer <api-key>
 *   Body:    multipart/form-data with field "file" (PNG, JPG or WebP)
 *            OR field "image_url" (public URL the backend will fetch)
 *   Returns: transparent PNG or JSON error
 */
@Slf4j
@RestController
@RequestMapping("/api/v2")
@RequiredArgsConstructor
@Tag(name = "Background Removal", description = "Remove the background of an image. Requires a STARTER or PRO API key.")
public class ApiV2Controller {

    private final ApiKeyService apiKeyService;
    private final WorkerClient  workerClient;

    private static final Set<String> ALLOWED_TYPES = Set.of("image/png", "image/jpeg", "image/webp");

    private static long maxBytesForPlan(ApiKey.Plan plan) {
        return switch (plan) {
            case PRO     -> 50L * 1024 * 1024;
            case STARTER -> 15L * 1024 * 1024;
            default      ->  5L * 1024 * 1024;
        };
    }

    /** Canonical endpoint documented in the API page. */
    @Operation(
        summary = "Remove background from an image",
        description = "Upload an image file or provide a public image URL. Returns a transparent PNG. " +
                      "Requires a STARTER or PRO API key in the Authorization header.",
        security = @SecurityRequirement(name = "bearerAuth")
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Transparent PNG image",
                content = @Content(mediaType = "image/png")),
        @ApiResponse(responseCode = "400", description = "Invalid input (unsupported format, file too large, etc.)",
                content = @Content(mediaType = "application/json")),
        @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                content = @Content(mediaType = "application/json")),
        @ApiResponse(responseCode = "403", description = "FREE plan — upgrade to STARTER or PRO required",
                content = @Content(mediaType = "application/json")),
        @ApiResponse(responseCode = "429", description = "Monthly request limit exceeded",
                content = @Content(mediaType = "application/json"))
    })
    @PostMapping(value = "/remove-background", consumes = org.springframework.http.MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> removeBackground(
            @Parameter(description = "Bearer API key", required = true, example = "Bearer rmbg_...")
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @Parameter(description = "Image file to process (PNG, JPG or WebP). Required if image_url is not provided.")
            @RequestParam(required = false) MultipartFile file,
            @Parameter(description = "Public URL of an image to fetch and process. Required if file is not provided.")
            @RequestParam(name = "image_url", required = false) String imageUrl,
            @Parameter(description = "Output format: png (default), jpeg, or webp.")
            @RequestParam(name = "output_format", required = false, defaultValue = "png") String outputFormat) {
        return handleRequest(authHeader, file, imageUrl, outputFormat);
    }

    /** Legacy alias — kept for backwards compatibility. */
    @Operation(hidden = true)
    @PostMapping("/process")
    public ResponseEntity<?> process(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestParam(required = false) MultipartFile file,
            @RequestParam(name = "image_url", required = false) String imageUrl,
            @RequestParam(name = "output_format", required = false, defaultValue = "png") String outputFormat) {
        return handleRequest(authHeader, file, imageUrl, outputFormat);
    }

    private ResponseEntity<?> handleRequest(String authHeader, MultipartFile file, String imageUrl, String outputFormat) {

        // ── 1. Authenticate ───────────────────────────────────────────────────
        String token = extractToken(authHeader);
        if (token == null) {
            return unauthorized("Authorization header missing. Expected: Bearer <api-key>");
        }

        ApiKey apiKey = apiKeyService.findByToken(token).orElse(null);
        if (apiKey == null) return unauthorized("Invalid API key.");

        if (!apiKeyService.validateAndConsume(token)) {
            return ResponseEntity.status(429).body(Map.of(
                    "error",     "RATE_LIMIT_EXCEEDED",
                    "plan",      apiKey.getPlan().name(),
                    "remaining", 0,
                    "resetAt",   "—",
                    "upgrade",   "https://remove-bg.to/api"
            ));
        }

        String quality = apiKey.getPlan() == ApiKey.Plan.FREE ? "free" : "pro";

        // ── 2. Resolve input ──────────────────────────────────────────────────
        Path tmp = null;
        String filename;
        byte[] imageBytes;

        try {
            if (file != null && !file.isEmpty()) {
                // ── File upload path ──
                String ct = file.getContentType();
                if (ct == null || !ALLOWED_TYPES.contains(ct)) {
                    return ResponseEntity.badRequest().body(Map.of("error", "Only PNG, JPG and WebP are allowed."));
                }
                long maxBytes = maxBytesForPlan(apiKey.getPlan());
                if (file.getSize() > maxBytes) {
                    return ResponseEntity.badRequest().body(Map.of("error",
                            "File must be at most " + (maxBytes / 1024 / 1024) + " MB (plan: " + apiKey.getPlan() + ")."));
                }
                imageBytes = file.getBytes();
                if (ImageIO.read(new ByteArrayInputStream(imageBytes)) == null) {
                    return ResponseEntity.badRequest().body(Map.of("error", "File is not a readable image."));
                }
                filename = file.getOriginalFilename();
                if (filename == null || filename.isBlank()) filename = "image.jpg";

            } else if (imageUrl != null && !imageUrl.isBlank()) {
                // ── URL fetch path ──
                if (!imageUrl.startsWith("http://") && !imageUrl.startsWith("https://")) {
                    return ResponseEntity.badRequest().body(Map.of("error", "image_url must start with http:// or https://"));
                }
                long maxBytes = maxBytesForPlan(apiKey.getPlan());
                try {
                    imageBytes = fetchUrl(imageUrl, maxBytes);
                } catch (SecurityException e) {
                    log.warn("SSRF attempt blocked for image_url: {}", imageUrl);
                    return ResponseEntity.badRequest().body(Map.of("error",
                            "image_url must point to a public internet address."));
                } catch (IOException e) {
                    return ResponseEntity.badRequest().body(Map.of("error",
                            "Could not fetch image_url: " + e.getMessage()));
                }
                if (imageBytes.length > maxBytes) {
                    return ResponseEntity.badRequest().body(Map.of("error",
                            "Remote image exceeds the " + (maxBytes / 1024 / 1024) + " MB limit for your plan."));
                }
                if (ImageIO.read(new ByteArrayInputStream(imageBytes)) == null) {
                    return ResponseEntity.badRequest().body(Map.of("error", "URL did not return a readable image."));
                }
                URL parsed = new URL(imageUrl);
                String path = parsed.getPath();
                filename = path.substring(path.lastIndexOf('/') + 1);
                if (filename.isBlank()) filename = "image.jpg";

            } else {
                return ResponseEntity.badRequest().body(Map.of("error", "Provide either 'file' (multipart) or 'image_url'."));
            }

            // ── 3. Validate output format ─────────────────────────────────────
            String fmt = (outputFormat == null || outputFormat.isBlank()) ? "png"
                    : outputFormat.toLowerCase().trim();
            if (!Set.of("png", "jpeg", "jpg", "webp").contains(fmt)) {
                return ResponseEntity.badRequest().body(Map.of(
                        "error", "output_format must be one of: png, jpeg, webp"));
            }
            if ("jpg".equals(fmt)) fmt = "jpeg";

            // ── 4. Write temp file & process (worker handles format conversion) ─
            tmp = Files.createTempFile("api-v2-", "-" + filename);
            Files.write(tmp, imageBytes);
            byte[] result = workerClient.processImage(tmp, filename, quality, fmt);

            MediaType mediaType = switch (fmt) {
                case "jpeg" -> MediaType.IMAGE_JPEG;
                case "webp" -> MediaType.parseMediaType("image/webp");
                default     -> MediaType.IMAGE_PNG;
            };
            String disposition = "attachment; filename=\"result." + (fmt.equals("jpeg") ? "jpg" : fmt) + "\"";
            return ResponseEntity.ok()
                    .contentType(mediaType)
                    .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                    .body(result);

        } catch (Exception e) {
            log.error("API v2 processing failed", e);
            return ResponseEntity.status(500).body(Map.of("error", "Processing failed."));
        } finally {
            if (tmp != null) { try { Files.deleteIfExists(tmp); } catch (Exception ignored) {} }
        }
    }

    // ── SSRF-safe URL fetch ───────────────────────────────────────────────────

    private static final int URL_CONNECT_TIMEOUT_MS = 5_000;
    private static final int URL_READ_TIMEOUT_MS    = 20_000;
    private static final int URL_MAX_REDIRECTS      = 3;

    /**
     * Fetches at most {@code maxBytes + 1} bytes from a public HTTP/HTTPS URL.
     *
     * <p>Blocks private/loopback/link-local addresses at each hop to prevent
     * Server-Side Request Forgery (SSRF).  Redirects are followed manually so
     * every destination is validated before connecting.
     *
     * @throws SecurityException if the URL resolves to a private/reserved address
     * @throws IOException       on network or HTTP errors
     */
    private static byte[] fetchUrl(String imageUrl, long maxBytes)
            throws IOException {

        URL url = new URL(imageUrl);

        for (int hop = 0; hop <= URL_MAX_REDIRECTS; hop++) {
            // Resolve host and block private / reserved ranges before opening a connection.
            InetAddress addr = InetAddress.getByName(url.getHost());
            if (isPrivateAddress(addr)) {
                throw new SecurityException(
                        "Host " + url.getHost() + " resolves to a private/reserved address");
            }

            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);   // validate each hop
            conn.setConnectTimeout(URL_CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(URL_READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", "remove-bg.to/1.0");

            int status = conn.getResponseCode();

            if (status == 301 || status == 302 || status == 303
                    || status == 307 || status == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.isBlank()) {
                    throw new IOException("Redirect without Location header");
                }
                url = new URL(url, location);   // resolve relative redirects
                continue;
            }

            if (status < 200 || status >= 300) {
                conn.disconnect();
                throw new IOException("HTTP " + status + " fetching image_url");
            }

            // Read at most maxBytes+1 so the caller can detect over-limit.
            try (InputStream is = conn.getInputStream()) {
                return is.readNBytes((int) maxBytes + 1);
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("Too many redirects for image_url");
    }

    /**
     * Returns {@code true} for addresses that must never be reached via
     * user-supplied URLs: loopback, link-local (169.254/16), site-local
     * (10/8, 172.16/12, 192.168/16), multicast, and unresolved.
     */
    private static boolean isPrivateAddress(InetAddress addr) {
        return addr.isLoopbackAddress()
            || addr.isSiteLocalAddress()
            || addr.isLinkLocalAddress()
            || addr.isMulticastAddress()
            || addr.isAnyLocalAddress();
    }

    private String extractToken(String header) {
        if (header == null) return null;
        header = header.trim();
        if (header.startsWith("Bearer ")) return header.substring(7).trim();
        return header.isBlank() ? null : header;
    }

    private ResponseEntity<Map<String, String>> unauthorized(String msg) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", msg));
    }
}
