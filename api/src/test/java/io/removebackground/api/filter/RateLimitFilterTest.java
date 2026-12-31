package io.removebackground.api.filter;

import io.removebackground.api.service.ClientIpService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.io.PrintWriter;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Regression tests for the Redis-backed rate limiter: job creation per hour and the public API
 * ({@code /api/v2}) per minute (previously an in-memory ConcurrentHashMap, which reset on every
 * deploy and didn't work across multiple API instances).
 */
@SuppressWarnings("unchecked")
class RateLimitFilterTest {

    private static HttpServletRequest jobCreateRequest(String ip) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn("POST");
        when(request.getRequestURI()).thenReturn("/api/v1/jobs");
        when(request.getRemoteAddr()).thenReturn(ip);
        return request;
    }

    @Test
    void allowsRequestAtTheLimit() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(20L);

        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);
        HttpServletRequest request = jobCreateRequest("203.0.113.5");
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(response, never()).setStatus(429);
    }

    @Test
    void blocksRequestOverTheLimit() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(21L);

        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);
        HttpServletRequest request = jobCreateRequest("203.0.113.6");
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getWriter()).thenReturn(mock(PrintWriter.class));
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(response).setStatus(429);
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void setsOneHourExpiryOnlyOnFirstRequestInWindow() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(1L);

        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);
        HttpServletRequest request = jobCreateRequest("203.0.113.7");
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(redis).expire(anyString(), eq(Duration.ofHours(1)));
    }

    @Test
    void doesNotRenewExpiryOnSubsequentRequests() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(2L);

        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);
        HttpServletRequest request = jobCreateRequest("203.0.113.8");
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(redis, never()).expire(anyString(), any(Duration.class));
    }

    @Test
    void failsOpenWhenRedisIsUnavailable() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new RuntimeException("connection refused"));

        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);
        HttpServletRequest request = jobCreateRequest("203.0.113.9");
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(response, never()).setStatus(429);
    }

    /** The public API has its own bucket, so web uploads and API calls cannot lock each other out. */
    @Test
    void publicApiHasItsOwnPerMinuteBucket() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(1L);

        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);
        filter.doFilter(apiCall("203.0.113.10"), mock(HttpServletResponse.class), mock(FilterChain.class));

        verify(valueOps).increment("ratelimit:apiv2:203.0.113.10");
        verify(redis).expire("ratelimit:apiv2:203.0.113.10", Duration.ofMinutes(1));
    }

    @Test
    void publicApiAllowsSixtyCallsAMinuteThenAnswers429WithRetryAfter() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(60L, 61L);

        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);
        HttpServletRequest request = apiCall("203.0.113.11");
        HttpServletResponse response = mock(HttpServletResponse.class);
        PrintWriter body = mock(PrintWriter.class);
        when(response.getWriter()).thenReturn(body);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
        verify(response, never()).setStatus(429);

        filter.doFilter(request, response, chain);
        verify(response).setStatus(429);
        verify(response).setHeader("Retry-After", "60");
        verify(body).write(contains("TOO_MANY_REQUESTS"));
        verify(chain, times(1)).doFilter(any(), any());
    }

    private static HttpServletRequest apiCall(String ip) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn("POST");
        when(request.getRequestURI()).thenReturn("/api/v2/remove-background");
        when(request.getRemoteAddr()).thenReturn(ip);
        return request;
    }

    @Test
    void ignoresRequestsThatAreNotJobCreation() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn("GET");
        when(request.getRequestURI()).thenReturn("/api/v1/jobs/some-id");
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verifyNoInteractions(redis);
    }

    /** A lost INCR reply or a failed EXPIRE leaves the key without TTL; it must not block the IP for good. */
    @Test
    void restoresTheExpiryOfAStuckJobCreationKey() throws Exception {
        assertExpiryRestored(jobCreateRequest("203.0.113.12"), "ratelimit:jobcreate:203.0.113.12",
                21L, Duration.ofHours(1));
    }

    @Test
    void restoresTheExpiryOfAStuckPublicApiKey() throws Exception {
        assertExpiryRestored(apiCall("203.0.113.13"), "ratelimit:apiv2:203.0.113.13",
                61L, Duration.ofMinutes(1));
    }

    private static void assertExpiryRestored(HttpServletRequest request, String key, long count, Duration window)
            throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(key)).thenReturn(count);
        when(redis.getExpire(key)).thenReturn(-1L);

        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getWriter()).thenReturn(mock(PrintWriter.class));

        filter.doFilter(request, response, mock(FilterChain.class));

        verify(redis).expire(key, window);
        verify(response).setStatus(429);
    }

    /** Renewing a running window on every rejected call would lock a busy client out for good. */
    @Test
    void doesNotExtendARunningWindowOverTheLimit() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(21L);
        when(redis.getExpire(anyString())).thenReturn(30L);

        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getWriter()).thenReturn(mock(PrintWriter.class));

        filter.doFilter(jobCreateRequest("203.0.113.14"), response, mock(FilterChain.class));

        verify(redis, never()).expire(anyString(), any(Duration.class));
        verify(response).setStatus(429);
    }

    /** Restoring the expiry is a repair on the side; if it fails, the limit still holds. */
    @Test
    void stillBlocksWhenTheExpiryCannotBeChecked() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(21L);
        when(redis.getExpire(anyString())).thenThrow(new RuntimeException("timeout"));

        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getWriter()).thenReturn(mock(PrintWriter.class));
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(jobCreateRequest("203.0.113.16"), response, chain);

        verify(response).setStatus(429);
        verify(chain, never()).doFilter(any(), any());
    }

    /** Behind the proxy, each limited path counts in its own bucket for the forwarded client IP. */
    @Test
    void countsEachPathInItsOwnBucketPerForwardedIp() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);

        for (String path : List.of("/api/v1/jobs", "/api/v2/process", "/api/v1/auth/login")) {
            HttpServletRequest request = mock(HttpServletRequest.class);
            when(request.getMethod()).thenReturn("POST");
            when(request.getRequestURI()).thenReturn(path);
            when(request.getRemoteAddr()).thenReturn("127.0.0.1");
            when(request.getHeader("X-Forwarded-For")).thenReturn("203.0.113.15");
            filter.doFilter(request, mock(HttpServletResponse.class), mock(FilterChain.class));
        }

        verify(valueOps).increment("ratelimit:jobcreate:203.0.113.15");
        verify(valueOps).increment("ratelimit:apiv2:203.0.113.15");
        verify(valueOps).increment("ratelimit:auth:203.0.113.15");
        verifyNoMoreInteractions(valueOps);
    }

    /** HD downloads are counted apart, so they never use up the uploads. */
    @Test
    void hdDownloadsHaveTheirOwnBucket() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(1L);

        new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis).doFilter(
                post("/api/v1/jobs/job-1/files/file-1/hd", "203.0.113.30"),
                mock(HttpServletResponse.class), mock(FilterChain.class));

        verify(valueOps).increment("ratelimit:hd:203.0.113.30");
        verifyNoMoreInteractions(valueOps);
    }

    @Test
    void everyWayToUploadStillCounts() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(2L);
        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);

        // The last two reach an upload endpoint, but look like an HD download once decoded.
        for (String path : List.of("/api/v1/jobs", "/api/v1/jobs/from-url", "/api/v1/%6Aobs", "/api/v1/jobs;a=%2Fhd",
                "/api/v1/jobs/from-url;a=%2Ffiles%2Fb%2Fhd")) {
            filter.doFilter(post(path, "203.0.113.31"), mock(HttpServletResponse.class), mock(FilterChain.class));
        }

        verify(valueOps, times(5)).increment("ratelimit:jobcreate:203.0.113.31");
        verifyNoMoreInteractions(valueOps);
    }

    /** The website tells this apart from a used-up plan limit or HD credit by the code. */
    @Test
    void aRefusedUploadOrHdDownloadCarriesACode() throws Exception {
        for (String path : List.of("/api/v1/jobs", "/api/v1/jobs/job-1/files/file-1/hd")) {
            StringRedisTemplate redis = mock(StringRedisTemplate.class);
            ValueOperations<String, String> valueOps = mock(ValueOperations.class);
            when(redis.opsForValue()).thenReturn(valueOps);
            when(valueOps.increment(anyString())).thenReturn(21L);
            HttpServletResponse response = mock(HttpServletResponse.class);
            PrintWriter writer = mock(PrintWriter.class);
            when(response.getWriter()).thenReturn(writer);
            FilterChain chain = mock(FilterChain.class);

            new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis)
                    .doFilter(post(path, "203.0.113.32"), response, chain);

            verify(response).setStatus(429);
            verify(response).setHeader("Retry-After", "3600");
            verify(writer).write("{\"error\":\"TOO_MANY_REQUESTS\"}");
            verify(chain, never()).doFilter(any(), any());
        }
    }

    private static HttpServletRequest post(String path, String ip) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getMethod()).thenReturn("POST");
        when(request.getRequestURI()).thenReturn(path);
        when(request.getRemoteAddr()).thenReturn(ip);
        return request;
    }

    @Test
    void countsAccountRequestsPerIp() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(1L);
        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);
        List<String> actions = List.of("register", "login", "forgot-password", "reset-password",
                "change-password", "resend-verification");

        for (String action : actions) {
            filter.doFilter(post("/api/v1/auth/" + action, "203.0.113.20"),
                    mock(HttpServletResponse.class), mock(FilterChain.class));
        }

        verify(valueOps, times(actions.size())).increment("ratelimit:auth:203.0.113.20");
        verify(redis, times(actions.size())).expire("ratelimit:auth:203.0.113.20", Duration.ofMinutes(15));
    }

    @Test
    void allowsThirtyAccountRequests() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(30L);
        HttpServletRequest request = post("/api/v1/auth/login", "203.0.113.21");
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis).doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    void refusesTheThirtyFirstAccountRequest() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(31L);
        HttpServletResponse response = mock(HttpServletResponse.class);
        PrintWriter writer = mock(PrintWriter.class);
        when(response.getWriter()).thenReturn(writer);
        FilterChain chain = mock(FilterChain.class);

        new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis)
                .doFilter(post("/api/v1/auth/login", "203.0.113.22"), response, chain);

        verify(response).setStatus(429);
        verify(writer).write(contains("TOO_MANY_ATTEMPTS"));
        verify(chain, never()).doFilter(any(), any());
    }

    @Test
    void profileChangesAndCheckoutCountInBucketsOfTheirOwn() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(valueOps);
        when(valueOps.increment(anyString())).thenReturn(1L);
        RateLimitFilter filter = new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis);
        HttpServletRequest profile = post("/api/v1/auth/profile", "203.0.113.40");
        when(profile.getMethod()).thenReturn("PUT");

        for (HttpServletRequest request : List.of(profile, post("/api/v1/user/checkout", "203.0.113.40"))) {
            filter.doFilter(request, mock(HttpServletResponse.class), mock(FilterChain.class));
        }

        verify(valueOps).increment("ratelimit:profile:203.0.113.40");
        verify(redis).expire("ratelimit:profile:203.0.113.40", Duration.ofMinutes(15));
        verify(valueOps).increment("ratelimit:checkout:203.0.113.40");
        verify(redis).expire("ratelimit:checkout:203.0.113.40", Duration.ofHours(1));
        verifyNoMoreInteractions(valueOps);
    }

    @Test
    void neverCountsSignOut() throws Exception {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        HttpServletRequest request = post("/api/v1/auth/logout", "203.0.113.23");
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        new RateLimitFilter(new ClientIpService("127.0.0.1,::1"), redis).doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        verifyNoInteractions(redis);
    }
}
