package io.removebackground.api.filter;

import io.removebackground.api.service.ClientIpService;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * Limits requests per client IP, each group in its own bucket: POSTs for job creation, HD downloads and
 * checkout to 20 an hour each, the account endpoints and profile changes (PUT) to 30 in 15 minutes each, the
 * public API ({@code /api/v2}) to 60 a minute. The payment webhook limits itself. Redis-backed (same pattern as
 * {@link io.removebackground.api.service.IpRateLimitService}) so the limit is shared
 * across all API instances and survives restarts — the previous in-memory
 * ConcurrentHashMap reset on every deploy and didn't work across replicas.
 *
 * <p><b>Fail-open:</b> if Redis is unavailable, requests are allowed through so
 * legitimate users are never blocked by an infrastructure issue.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RateLimitFilter implements Filter {

    private final ClientIpService clientIpService;
    private final StringRedisTemplate redis;

    private static final int MAX_REQUESTS = 20;
    private static final Duration WINDOW = Duration.ofHours(1);
    private static final int AUTH_MAX_REQUESTS = 30;
    private static final Duration AUTH_WINDOW = Duration.ofMinutes(15);
    private static final int API_MAX_REQUESTS = 60;
    private static final Duration API_WINDOW = Duration.ofMinutes(1);

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest httpReq = (HttpServletRequest) request;
        HttpServletResponse httpRes = (HttpServletResponse) response;

        // The profile is the only PUT that counts: DELETE and PUT elsewhere must not use up another limit.
        if ("PUT".equalsIgnoreCase(httpReq.getMethod()) && decodedPath(httpReq).contains("/api/v1/auth/profile")) {
            if (!isAllowed("ratelimit:profile:" + clientIpService.resolve(httpReq), AUTH_MAX_REQUESTS, AUTH_WINDOW)) {
                httpRes.setHeader("Retry-After", String.valueOf(AUTH_WINDOW.toSeconds()));
                reject(httpRes, "{\"error\":\"TOO_MANY_REQUESTS\"}");
                return;
            }
        } else if ("POST".equalsIgnoreCase(httpReq.getMethod())) {
            String path = decodedPath(httpReq);

            if (path.contains("/api/v1/jobs")) {
                // HD downloads are counted apart: they are limited too, but never use up the uploads.
                // The whole route, so no upload can pass as one by merely ending in /hd.
                String bucket = path.matches(".*/api/v1/jobs/[^/;]+/files/[^/;]+/hd") ? "ratelimit:hd:" : "ratelimit:jobcreate:";
                if (!isAllowed(bucket + clientIpService.resolve(httpReq), MAX_REQUESTS, WINDOW)) {
                    httpRes.setHeader("Retry-After", String.valueOf(WINDOW.toSeconds()));
                    reject(httpRes, "{\"error\":\"TOO_MANY_REQUESTS\"}");
                    return;
                }
            } else if (path.contains("/api/v1/auth/") && !path.endsWith("/logout")) {
                if (!isAllowed("ratelimit:auth:" + clientIpService.resolve(httpReq), AUTH_MAX_REQUESTS, AUTH_WINDOW)) {
                    httpRes.setHeader("Retry-After", String.valueOf(AUTH_WINDOW.toSeconds()));
                    reject(httpRes, "{\"error\":\"TOO_MANY_ATTEMPTS\"}");
                    return;
                }
            } else if (path.contains("/api/v1/user/checkout")) {
                if (!isAllowed("ratelimit:checkout:" + clientIpService.resolve(httpReq), MAX_REQUESTS, WINDOW)) {
                    httpRes.setHeader("Retry-After", String.valueOf(WINDOW.toSeconds()));
                    reject(httpRes, "{\"error\":\"TOO_MANY_REQUESTS\"}");
                    return;
                }
            } else if (path.contains("/api/v2/")) {
                if (!isAllowed("ratelimit:apiv2:" + clientIpService.resolve(httpReq), API_MAX_REQUESTS, API_WINDOW)) {
                    httpRes.setHeader("Retry-After", String.valueOf(API_WINDOW.toSeconds()));
                    reject(httpRes, "{\"error\":\"TOO_MANY_REQUESTS\",\"message\":\"At most "
                            + API_MAX_REQUESTS + " requests per minute.\"}");
                    return;
                }
            }
        }

        chain.doFilter(request, response);
    }

    /** Decoded, as routing decodes too: /api/%762/... reaches the same controller. */
    private static String decodedPath(HttpServletRequest request) {
        return UriUtils.decode(request.getRequestURI(), StandardCharsets.UTF_8);
    }

    private void reject(HttpServletResponse response, String json) throws IOException {
        response.setStatus(429);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(json);
    }

    private boolean isAllowed(String key, int max, Duration window) {
        try {
            Long count = redis.opsForValue().increment(key);
            boolean allowed = count == null || count <= max;
            // The first request starts the clock. A key without expiry (lost INCR reply, failed EXPIRE)
            // would block the IP for good, so a rejected request sets it again.
            // shortcut: heals only over the limit, so that IP waits one extra window; check every request if that matters.
            // Own try: if this fails, the decision above still stands.
            try {
                if (count != null && (count == 1L || (!allowed && redis.getExpire(key) == -1L))) {
                    redis.expire(key, window);
                }
            } catch (Exception e) {
                log.warn("Redis unavailable (rate limit) — expiry not set: {}", e.getMessage());
            }
            return allowed;
        } catch (Exception e) {
            log.warn("Redis unavailable (rate limit) — failing open: {}", e.getMessage());
            return true;
        }
    }
}
