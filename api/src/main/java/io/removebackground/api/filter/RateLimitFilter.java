package io.removebackground.api.filter;

import io.removebackground.api.service.ClientIpService;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Duration;

/**
 * Limits job creation to 20 requests per IP per hour. Redis-backed (same pattern as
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

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest httpReq = (HttpServletRequest) request;
        HttpServletResponse httpRes = (HttpServletResponse) response;

        if ("POST".equalsIgnoreCase(httpReq.getMethod())
                && httpReq.getRequestURI().contains("/api/v1/jobs")) {

            String ip = clientIpService.resolve(httpReq);
            if (!isAllowed(ip)) {
                httpRes.setStatus(429);
                httpRes.setContentType("application/json;charset=UTF-8");
                httpRes.getWriter().write(
                        "{\"error\":\"Zu viele Anfragen. Bitte warte eine Stunde und versuche es erneut.\"}");
                return;
            }
        }

        chain.doFilter(request, response);
    }

    private String key(String ip) {
        return "ratelimit:jobcreate:" + ip;
    }

    private boolean isAllowed(String ip) {
        try {
            String k = key(ip);
            Long count = redis.opsForValue().increment(k);
            if (count != null && count == 1L) {
                // First request in this window — start the 1-hour clock
                redis.expire(k, WINDOW);
            }
            return count == null || count <= MAX_REQUESTS;
        } catch (Exception e) {
            log.warn("Redis unavailable (job rate limit) — failing open: {}", e.getMessage());
            return true;
        }
    }
}
