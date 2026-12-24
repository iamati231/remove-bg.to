package io.removebackground.api.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/**
 * HTTP/HTTPS URL fetch for user-supplied URLs.
 * Refuses non-public addresses and other schemes at every redirect hop and gives up after a fixed time.
 */
public final class UrlFetchUtil {

    private UrlFetchUtil() {}

    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS    = 20_000;
    private static final int MAX_REDIRECTS      = 3;
    private static final Duration DEADLINE      = Duration.ofSeconds(30);

    /**
     * Fetches at most {@code maxBytes + 1} bytes from a public HTTP/HTTPS URL.
     *
     * @throws SecurityException if any hop resolves to a private/reserved address
     * @throws IOException       on network or HTTP errors
     */
    public static byte[] fetch(String imageUrl, long maxBytes) throws IOException {
        return fetch(imageUrl, maxBytes, DEADLINE, UrlFetchUtil::isPrivate);
    }

    // Package-private so tests can use a local server and a short deadline.
    static byte[] fetch(String imageUrl, long maxBytes, Duration deadline, Predicate<InetAddress> blocked)
            throws IOException {
        URL url = new URL(imageUrl);
        long end = System.nanoTime() + deadline.toNanos();

        // The read timeout only limits each single read, so a server that sends byte by byte
        // could hold the request forever. Disconnecting at the deadline ends that.
        AtomicReference<HttpURLConnection> current = new AtomicReference<>();
        CompletableFuture<Void> watchdog = CompletableFuture.runAsync(() -> {
            HttpURLConnection open = current.get();
            if (open != null) open.disconnect();
        }, CompletableFuture.delayedExecutor(deadline.toMillis(), TimeUnit.MILLISECONDS));

        try {
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                requireAllowedTarget(url, blocked);
                requireTimeLeft(end);

                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                current.set(conn);
                conn.setInstanceFollowRedirects(false);
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setRequestProperty("User-Agent", "remove-bg.to/1.0");
                // No reuse, so that closing never reads the rest of an unwanted body.
                conn.setRequestProperty("Connection", "close");

                try {
                    int status = conn.getResponseCode();
                    requireTimeLeft(end);

                    if (status == 301 || status == 302 || status == 303
                            || status == 307 || status == 308) {
                        String location = conn.getHeaderField("Location");
                        if (location == null || location.isBlank()) {
                            throw new IOException("Redirect without Location header");
                        }
                        url = new URL(url, location);
                        continue;
                    }

                    if (status < 200 || status >= 300) {
                        throw new IOException("HTTP " + status + " fetching URL");
                    }

                    try (InputStream is = conn.getInputStream()) {
                        return readUntil(is, (int) maxBytes + 1, end);
                    }
                } finally {
                    conn.disconnect();
                }
            }
            throw new IOException("Too many redirects");
        } finally {
            watchdog.cancel(false);
        }
    }

    // Disconnecting does not stop a running body read, so the time is checked between the reads.
    private static byte[] readUntil(InputStream in, int limit, long end) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        while (body.size() < limit) {
            int read = in.read(buffer, 0, Math.min(buffer.length, limit - body.size()));
            // Also after the last read: a disconnect can look like a normal end of the stream.
            requireTimeLeft(end);
            if (read < 0) break;
            body.write(buffer, 0, read);
        }
        return body.toByteArray();
    }

    // shortcut: the connection resolves the name again, so a DNS answer that changes in between is only
    // held off by the JVM's lookup cache. Pinning the checked address needs an HTTP client with its own resolver.
    private static void requireAllowedTarget(URL url, Predicate<InetAddress> blocked) throws IOException {
        if (!"http".equals(url.getProtocol()) && !"https".equals(url.getProtocol())) {
            throw new SecurityException("Only http and https URLs are fetched");
        }
        for (InetAddress address : InetAddress.getAllByName(url.getHost())) {
            if (blocked.test(address)) {
                throw new SecurityException("Host " + url.getHost() + " resolves to a private/reserved address");
            }
        }
    }

    private static void requireTimeLeft(long end) throws IOException {
        if (System.nanoTime() - end >= 0) {
            throw new IOException("Fetching the URL took too long");
        }
    }

    /** True for every address that is not a public unicast address. */
    public static boolean isPrivate(InetAddress addr) {
        if (addr.isLoopbackAddress()
                || addr.isSiteLocalAddress()
                || addr.isLinkLocalAddress()
                || addr.isMulticastAddress()
                || addr.isAnyLocalAddress()) {
            return true;
        }
        byte[] b = addr.getAddress();
        int first = b[0] & 0xff;
        int second = b[1] & 0xff;
        if (b.length == 4) {
            return first == 0                                       // "this network"
                    || (first == 100 && (second & 0xc0) == 64)      // 100.64.0.0/10, carrier NAT and VPNs
                    || (first == 192 && second == 0 && b[2] == 0)   // 192.0.0.0/24, protocol assignments
                    || (first == 198 && (second & 0xfe) == 18)      // 198.18.0.0/15, benchmarking
                    || first >= 240;                                // reserved and broadcast
        }
        // IPv6: only global unicast (2000::/3) is public. This leaves out fc00::/7 and NAT64. Teredo
        // (2001::/32) and 6to4 (2002::/16) lie inside it but carry an IPv4 address that may be private.
        return (first & 0xe0) != 0x20
                || (first == 0x20 && second == 0x02)
                || (first == 0x20 && second == 0x01 && b[2] == 0 && b[3] == 0);
    }
}
