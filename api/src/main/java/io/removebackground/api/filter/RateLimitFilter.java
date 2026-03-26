package io.removebackground.api.filter;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limits job creation to 20 requests per IP per hour.
 */
@Component
public class RateLimitFilter implements Filter {

    private static final int MAX_REQUESTS = 20;
    private static final long WINDOW_MS = 60 * 60 * 1000L; // 1 hour

    // Stores a circular buffer of timestamps per IP (size = MAX_REQUESTS)
    private final ConcurrentHashMap<String, long[]> ipTimestamps = new ConcurrentHashMap<>();

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {

        HttpServletRequest httpReq = (HttpServletRequest) request;
        HttpServletResponse httpRes = (HttpServletResponse) response;

        if ("POST".equalsIgnoreCase(httpReq.getMethod())
                && httpReq.getRequestURI().contains("/api/v1/jobs")) {

            String ip = getClientIp(httpReq);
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

    private boolean isAllowed(String ip) {
        long now = System.currentTimeMillis();
        long[] slots = ipTimestamps.computeIfAbsent(ip, k -> new long[MAX_REQUESTS]);
        synchronized (slots) {
            int count = 0;
            int oldestIdx = 0;
            for (int i = 0; i < slots.length; i++) {
                if (now - slots[i] < WINDOW_MS) count++;
                if (slots[i] < slots[oldestIdx]) oldestIdx = i;
            }
            if (count >= MAX_REQUESTS) return false;
            slots[oldestIdx] = now;
            return true;
        }
    }

    private String getClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
