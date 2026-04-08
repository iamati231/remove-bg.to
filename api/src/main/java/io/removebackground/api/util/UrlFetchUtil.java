package io.removebackground.api.util;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;

/**
 * SSRF-safe HTTP/HTTPS URL fetch utility.
 * Blocks private/loopback/link-local addresses at every redirect hop.
 */
public final class UrlFetchUtil {

    private UrlFetchUtil() {}

    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS    = 20_000;
    private static final int MAX_REDIRECTS      = 3;

    /**
     * Fetches at most {@code maxBytes + 1} bytes from a public HTTP/HTTPS URL.
     *
     * @throws SecurityException if any hop resolves to a private/reserved address
     * @throws IOException       on network or HTTP errors
     */
    public static byte[] fetch(String imageUrl, long maxBytes) throws IOException {
        URL url = new URL(imageUrl);

        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            InetAddress addr = InetAddress.getByName(url.getHost());
            if (isPrivate(addr)) {
                throw new SecurityException(
                        "Host " + url.getHost() + " resolves to a private/reserved address");
            }

            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("User-Agent", "remove-bg.to/1.0");

            int status = conn.getResponseCode();

            if (status == 301 || status == 302 || status == 303
                    || status == 307 || status == 308) {
                String location = conn.getHeaderField("Location");
                conn.disconnect();
                if (location == null || location.isBlank()) {
                    throw new IOException("Redirect without Location header");
                }
                url = new URL(url, location);
                continue;
            }

            if (status < 200 || status >= 300) {
                conn.disconnect();
                throw new IOException("HTTP " + status + " fetching URL");
            }

            try (InputStream is = conn.getInputStream()) {
                return is.readNBytes((int) maxBytes + 1);
            } finally {
                conn.disconnect();
            }
        }
        throw new IOException("Too many redirects");
    }

    public static boolean isPrivate(InetAddress addr) {
        return addr.isLoopbackAddress()
                || addr.isSiteLocalAddress()
                || addr.isLinkLocalAddress()
                || addr.isMulticastAddress()
                || addr.isAnyLocalAddress();
    }
}
