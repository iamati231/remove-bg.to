package io.removebackground.api.service;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ClientIpService {

    private final Set<String> trustedProxies;

    public ClientIpService(@Value("${app.security.trusted-proxies:127.0.0.1,::1}") String trustedProxiesConfig) {
        this.trustedProxies = Arrays.stream(trustedProxiesConfig.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
    }

    public String resolve(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr();
        String forwardedFor = request.getHeader("X-Forwarded-For");

        if (forwardedFor == null || forwardedFor.isBlank()) {
            return remoteAddr;
        }

        if (!trustedProxies.contains(remoteAddr)) {
            return remoteAddr;
        }

        String first = forwardedFor.split(",")[0].trim();
        return first.isBlank() ? remoteAddr : first;
    }
}
