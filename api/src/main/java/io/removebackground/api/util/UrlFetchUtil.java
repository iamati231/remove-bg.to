package io.removebackground.api.util;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/**
 * HTTP/HTTPS URL fetch for user-supplied URLs.
 * Refuses non-public addresses and other schemes at every redirect hop, sends requests only to an
 * address that passed that check, and gives up after a fixed time.
 */
public final class UrlFetchUtil {

    private UrlFetchUtil() {}

    /** A failure told in this class's own words, which the caller of the API may see. */
    public static final class FetchException extends IOException {
        public FetchException(String message) {
            super(message);
        }
    }

    @FunctionalInterface
    interface Lookup {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    private static final int CONNECT_TIMEOUT_MS = 5_000;
    private static final int READ_TIMEOUT_MS    = 20_000;
    private static final int MAX_REDIRECTS      = 3;
    private static final int MAX_HEADERS        = 100;
    private static final int MAX_HEADER_LINE    = 16 * 1024;
    private static final Duration DEADLINE      = Duration.ofSeconds(30);
    private static final String USER_AGENT      = "remove-bg.to/1.0";

    /**
     * Fetches at most {@code maxBytes + 1} bytes from a public HTTP/HTTPS URL.
     *
     * @throws SecurityException if any hop leads to a private/reserved address or another scheme
     * @throws IOException       on network or HTTP errors, or when the time is up
     */
    public static byte[] fetch(String imageUrl, long maxBytes) throws IOException {
        return fetch(imageUrl, maxBytes, DEADLINE, UrlFetchUtil::isPrivate, InetAddress::getAllByName,
                HttpsURLConnection.getDefaultSSLSocketFactory());
    }

    // Package-private so tests can use local servers, their own names and a short deadline.
    static byte[] fetch(String imageUrl, long maxBytes, Duration deadline, Predicate<InetAddress> blocked,
                        Lookup lookup, SSLSocketFactory tls) throws IOException {
        URL url = new URL(imageUrl);

        try (TimeLimit time = new TimeLimit(deadline)) {
            for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
                InetAddress address = requireAllowedTarget(url, blocked, lookup);

                try (Response response = "http".equals(url.getProtocol())
                        ? getPlain(url, address, time)
                        : getOverTls(url, blocked, tls, time)) {
                    int status = response.status();

                    if (status == 301 || status == 302 || status == 303
                            || status == 307 || status == 308) {
                        String location = response.location();
                        if (location == null || location.isBlank()) {
                            throw new FetchException("Redirect without Location header");
                        }
                        url = new URL(url, location);
                        continue;
                    }

                    if (status < 200 || status >= 300) {
                        throw new FetchException("HTTP " + status + " fetching URL");
                    }

                    return readUpTo(response.body(), (int) maxBytes + 1, time);
                }
            }
            throw new FetchException("Too many redirects");
        }
    }

    /** Checks the scheme and every address of the host, and returns the one to connect to. */
    private static InetAddress requireAllowedTarget(URL url, Predicate<InetAddress> blocked, Lookup lookup)
            throws IOException {
        if (!"http".equals(url.getProtocol()) && !"https".equals(url.getProtocol())) {
            throw new SecurityException("Only http and https URLs are fetched");
        }
        InetAddress[] addresses = lookup.resolve(url.getHost());
        for (InetAddress address : addresses) {
            if (blocked.test(address)) {
                throw blockedHost(url.getHost());
            }
        }
        return addresses[0];
    }

    private static SecurityException blockedHost(String host) {
        return new SecurityException("Host " + host + " resolves to a private/reserved address");
    }

    /**
     * Plain HTTP over a socket to the checked address. HttpURLConnection cannot do this: it resolves
     * the name itself, also when it silently asks a second time after a server hangs up.
     */
    private static Response getPlain(URL url, InetAddress address, TimeLimit time) throws IOException {
        String host = url.getHost();
        if (!host.chars().allMatch(c -> c > ' ' && c < 127)) {
            throw new FetchException("Unsupported host name");
        }
        Socket socket = new Socket(Proxy.NO_PROXY);
        try {
            time.watch(socket);
            socket.connect(new InetSocketAddress(address, url.getPort() < 0 ? 80 : url.getPort()),
                    CONNECT_TIMEOUT_MS);
            socket.setSoTimeout(READ_TIMEOUT_MS);

            String target = url.getFile().startsWith("/") ? url.getFile() : "/" + url.getFile();
            String request = "GET " + escape(target) + " HTTP/1.1\r\n"
                    + "Host: " + host + (url.getPort() < 0 ? "" : ":" + url.getPort()) + "\r\n"
                    + "User-Agent: " + USER_AGENT + "\r\n"
                    + "Accept: */*\r\n"
                    + "Accept-Encoding: identity\r\n"
                    + "Connection: close\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));

            InputStream in = new BufferedInputStream(socket.getInputStream());
            int status;
            Map<String, String> headers;
            do {
                status = readStatus(in);
                headers = readHeaders(in);
            } while (status < 200);   // interim responses such as 103 Early Hints come first

            return new Response(status, headers.get("Location"), body(in, headers), socket::close);
        } catch (IOException | RuntimeException e) {
            socket.close();
            throw e;
        }
    }

    /**
     * HTTPS stays with the JDK, which checks the certificate against the host name. It resolves the
     * name itself, so the address it actually reached is checked again before TLS starts.
     */
    private static Response getOverTls(URL url, Predicate<InetAddress> blocked, SSLSocketFactory tls,
                                       TimeLimit time) throws IOException {
        CheckedTls factory = new CheckedTls(tls, blocked, time);
        HttpsURLConnection conn = (HttpsURLConnection) url.openConnection(Proxy.NO_PROXY);
        conn.setSSLSocketFactory(factory);
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
        conn.setReadTimeout(READ_TIMEOUT_MS);
        conn.setRequestProperty("User-Agent", USER_AGENT);
        conn.setRequestProperty("Connection", "close");
        try {
            int status = conn.getResponseCode();
            InputStream body = status >= 200 && status < 300 ? conn.getInputStream() : InputStream.nullInputStream();
            return new Response(status, conn.getHeaderField("Location"), body, conn::disconnect);
        } catch (IOException | RuntimeException e) {
            conn.disconnect();
            // The JDK wraps what the factory throws.
            if (factory.refusal != null) throw factory.refusal;
            throw e;
        }
    }

    private static int readStatus(InputStream in) throws IOException {
        String line = readLine(in);
        if (!line.matches("(?s)HTTP/1\\.\\d \\d{3}( .*)?")) {
            throw new FetchException("Not an HTTP response");
        }
        return Integer.parseInt(line.substring(9, 12));
    }

    private static Map<String, String> readHeaders(InputStream in) throws IOException {
        Map<String, String> headers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (int count = 0; count <= MAX_HEADERS; count++) {
            String line = readLine(in);
            if (line.isEmpty()) return headers;
            int colon = line.indexOf(':');
            if (colon > 0) headers.putIfAbsent(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
        }
        throw new FetchException("Too many response headers");
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder line = new StringBuilder();
        for (int c = in.read(); c != '\n'; c = in.read()) {
            if (c < 0) throw new FetchException("Response ended early");
            if (line.length() >= MAX_HEADER_LINE) throw new FetchException("Response line too long");
            if (c != '\r') line.append((char) c);
        }
        return line.toString();
    }

    private static InputStream body(InputStream in, Map<String, String> headers) throws IOException {
        if (headers.getOrDefault("Transfer-Encoding", "").toLowerCase(Locale.ROOT).endsWith("chunked")) {
            return new Body(in, 0, true);
        }
        String length = headers.get("Content-Length");
        return length == null ? in : new Body(in, size(length, 10), false);
    }

    private static long size(String text, int radix) throws IOException {
        try {
            long size = Long.parseLong(text.trim(), radix);
            if (size >= 0) return size;
        } catch (NumberFormatException e) {
            // reported below
        }
        throw new FetchException("Bad size in response");
    }

    /** Percent-encodes whatever may not stand in a request line, line breaks above all. */
    private static String escape(String target) {
        StringBuilder escaped = new StringBuilder();
        for (byte b : target.getBytes(StandardCharsets.UTF_8)) {
            if (b > ' ' && b < 127) escaped.append((char) b);
            else escaped.append(String.format("%%%02X", b & 0xff));
        }
        return escaped.toString();
    }

    // The time is also checked after the last read: a closed socket can look like a normal end.
    private static byte[] readUpTo(InputStream in, int limit, TimeLimit time) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        byte[] buffer = new byte[16 * 1024];
        while (body.size() < limit) {
            int read = in.read(buffer, 0, Math.min(buffer.length, limit - body.size()));
            time.check();
            if (read < 0) break;
            body.write(buffer, 0, read);
        }
        return body.toByteArray();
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

    private record Response(int status, String location, InputStream body, Closeable connection)
            implements Closeable {
        @Override
        public void close() throws IOException {
            connection.close();
        }
    }

    /** A body of an announced length or in chunks. Ending before that is an error. */
    private static final class Body extends InputStream {
        private final InputStream in;
        private boolean chunked;
        private long left;

        Body(InputStream in, long left, boolean chunked) {
            this.in = in;
            this.left = left;
            this.chunked = chunked;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (left == 0 && chunked) {
                String line = readLine(in);
                int extension = line.indexOf(';');
                left = size(extension < 0 ? line : line.substring(0, extension), 16);
                chunked = left > 0;   // the chunk of size 0 ends the body
            }
            if (left == 0) return -1;
            int read = in.read(buffer, offset, (int) Math.min(length, left));
            if (read < 0) throw new FetchException("Response ended early");
            left -= read;
            if (left == 0 && chunked && !readLine(in).isEmpty()) throw new FetchException("Bad chunk");
            return read;
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
        }
    }

    /** Closes the current socket when the time is up, which ends any connect or read on it. */
    private static final class TimeLimit implements AutoCloseable {
        private final long end;
        private final AtomicReference<Socket> current = new AtomicReference<>();
        private final CompletableFuture<Void> watchdog;

        TimeLimit(Duration limit) {
            end = System.nanoTime() + limit.toNanos();
            watchdog = CompletableFuture.runAsync(this::closeSocket,
                    CompletableFuture.delayedExecutor(limit.toNanos(), TimeUnit.NANOSECONDS));
        }

        void watch(Socket socket) throws IOException {
            current.set(socket);
            check();   // after the set: an earlier deadline is caught here, a later one closes the socket
        }

        void check() throws IOException {
            if (System.nanoTime() - end >= 0) {
                throw new FetchException("Fetching the URL took too long");
            }
        }

        private void closeSocket() {
            Socket socket = current.get();
            if (socket == null) return;
            try {
                socket.close();
            } catch (IOException ignored) {
                // it is being given up anyway
            }
        }

        @Override
        public void close() {
            watchdog.cancel(false);
        }
    }

    /** Starts TLS only on a connection that ended up on an allowed address. */
    private static final class CheckedTls extends SSLSocketFactory {
        private final SSLSocketFactory delegate;
        private final Predicate<InetAddress> blocked;
        private final TimeLimit time;
        private SecurityException refusal;

        CheckedTls(SSLSocketFactory delegate, Predicate<InetAddress> blocked, TimeLimit time) {
            this.delegate = delegate;
            this.blocked = blocked;
            this.time = time;
        }

        @Override
        public Socket createSocket(Socket socket, String host, int port, boolean autoClose) throws IOException {
            // shortcut: a name that moved to a blocked address still gets a bare TCP connection before this
            // refusal (no bytes are sent); resolving only once needs a client with its own resolver.
            if (blocked.test(socket.getInetAddress())) {
                socket.close();
                refusal = blockedHost(host);
                throw refusal;
            }
            time.watch(socket);
            return delegate.createSocket(socket, host, port, autoClose);
        }

        // The other variants would connect without the check.
        @Override
        public Socket createSocket(String host, int port) throws IOException {
            throw unchecked();
        }

        @Override
        public Socket createSocket(String host, int port, InetAddress local, int localPort) throws IOException {
            throw unchecked();
        }

        @Override
        public Socket createSocket(InetAddress host, int port) throws IOException {
            throw unchecked();
        }

        @Override
        public Socket createSocket(InetAddress host, int port, InetAddress local, int localPort) throws IOException {
            throw unchecked();
        }

        @Override
        public String[] getDefaultCipherSuites() {
            return delegate.getDefaultCipherSuites();
        }

        @Override
        public String[] getSupportedCipherSuites() {
            return delegate.getSupportedCipherSuites();
        }

        private static IOException unchecked() {
            return new IOException("Refusing an unchecked socket");
        }
    }
}
