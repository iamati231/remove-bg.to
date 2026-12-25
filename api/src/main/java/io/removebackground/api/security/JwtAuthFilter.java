package io.removebackground.api.security;

import io.removebackground.api.model.User;
import io.removebackground.api.repository.UserRepository;
import io.removebackground.api.service.JwtBlacklistService;
import io.removebackground.api.service.UserService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Component
@RequiredArgsConstructor
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final UserService userService;
    private final UserRepository userRepository;
    private final JwtBlacklistService jwtBlacklistService;
    private static final String COOKIE_NAME = "auth_token";
    private final SecurityContextRepository contextRepository = new RequestAttributeSecurityContextRepository();

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain chain) throws ServletException, IOException {

        String token = resolveToken(request);
        if (token == null || token.isBlank()) {
            chain.doFilter(request, response);
            return;
        }
        // Skip API v2 keys (they start with "rmbg_")
        if (token.startsWith("rmbg_")) {
            chain.doFilter(request, response);
            return;
        }

        if (jwtUtil.isValid(token) && SecurityContextHolder.getContext().getAuthentication() == null) {
            String email = jwtUtil.extractEmail(token);

            // Reject blacklisted (explicitly invalidated) tokens
            String jti = jwtUtil.extractJti(token);
            if (jti != null && jwtBlacklistService.isBlacklisted(jti)) {
                chain.doFilter(request, response);
                return;
            }

            // Reject deleted or locked accounts before granting authentication
            User dbUser = userRepository.findByEmailIgnoreCase(email).orElse(null);
            if (dbUser == null || dbUser.getDeletedAt() != null) {
                response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "ACCOUNT_DELETED");
                return;
            }
            if (dbUser.isLocked()) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "ACCOUNT_LOCKED");
                return;
            }

            // Reject tokens issued before the last password reset/change (stale on other devices), or
            // before this account existed: the address may have belonged to a removed one.
            Instant issuedAt = jwtUtil.extractIssuedAt(token);
            if (dbUser.getCreatedAt() != null && issuedAt.isBefore(dbUser.getCreatedAt().truncatedTo(ChronoUnit.SECONDS))
                    || dbUser.getTokensValidAfter() != null && issuedAt.isBefore(dbUser.getTokensValidAfter())) {
                chain.doFilter(request, response);
                return;
            }

            UserDetails userDetails = userService.loadUserByUsername(email);
            var auth = new UsernamePasswordAuthenticationToken(
                    userDetails, null, userDetails.getAuthorities());
            auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(auth);
            // The async pass of a DeferredResult skips this filter and reads the user from here.
            contextRepository.saveContext(SecurityContextHolder.getContext(), request, response);
        }

        chain.doFilter(request, response);
    }

    private String resolveToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7).trim();
        }
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
