package io.removebackground.api.service;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Resolves the real client IP from the request, honouring X-Forwarded-For
 * only when the direct caller is a trusted proxy.
 *
 * <p>Supports both exact IPs ({@code 127.0.0.1}) and CIDR ranges
 * ({@code 172.16.0.0/12}) in {@code APP_TRUSTED_PROXIES}, which allows
 * trusting the entire Docker internal network without knowing the exact
 * container IP at configuration time.
 */
@Slf4j
@Service
public class ClientIpService {

    private record CidrBlock(byte[] network, int prefixLen) {
        boolean contains(InetAddress addr) {
            byte[] raw = addr.getAddress();
            if (raw.length != network.length) return false; // IPv4 vs IPv6 mismatch
            int fullBytes = prefixLen / 8;
            int remainder = prefixLen % 8;
            for (int i = 0; i < fullBytes; i++) {
                if (raw[i] != network[i]) return false;
            }
            if (remainder > 0) {
                int mask = (0xFF << (8 - remainder)) & 0xFF;
                if ((raw[fullBytes] & mask) != (network[fullBytes] & mask)) return false;
            }
            return true;
        }
    }

    private final List<String>    exactProxies = new ArrayList<>();
    private final List<CidrBlock> cidrProxies  = new ArrayList<>();

    public ClientIpService(
            @Value("${app.security.trusted-proxies:127.0.0.1,::1}") String config) {
        Arrays.stream(config.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .forEach(entry -> {
                    if (entry.contains("/")) {
                        parseCidr(entry).ifPresent(cidrProxies::add);
                    } else {
                        exactProxies.add(entry);
                    }
                });
    }

    public String resolve(HttpServletRequest request) {
        String remoteAddr  = request.getRemoteAddr();
        String forwardedFor = request.getHeader("X-Forwarded-For");

        if (forwardedFor == null || forwardedFor.isBlank() || !isTrusted(remoteAddr)) {
            return remoteAddr;
        }

        String first = forwardedFor.split(",")[0].trim();
        return first.isBlank() ? remoteAddr : first;
    }

    private boolean isTrusted(String ip) {
        if (exactProxies.contains(ip)) return true;
        try {
            InetAddress addr = InetAddress.getByName(ip);
            return cidrProxies.stream().anyMatch(c -> c.contains(addr));
        } catch (UnknownHostException e) {
            return false;
        }
    }

    private java.util.Optional<CidrBlock> parseCidr(String cidr) {
        try {
            String[] parts = cidr.split("/");
            InetAddress network = InetAddress.getByName(parts[0]);
            int prefix = Integer.parseInt(parts[1]);
            return java.util.Optional.of(new CidrBlock(network.getAddress(), prefix));
        } catch (Exception e) {
            log.warn("Invalid CIDR in trusted-proxies config, ignoring '{}': {}", cidr, e.getMessage());
            return java.util.Optional.empty();
        }
    }
}
