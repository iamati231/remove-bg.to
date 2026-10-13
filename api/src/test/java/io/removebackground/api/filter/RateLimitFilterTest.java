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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Regression tests for the Redis-backed job-creation rate limiter (previously an
 * in-memory ConcurrentHashMap, which reset on every deploy and didn't work across
 * multiple API instances).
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
}
