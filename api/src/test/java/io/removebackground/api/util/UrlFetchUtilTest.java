package io.removebackground.api.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/** The fetch runs against local servers here, so most of these tests allow loopback explicitly. */
class UrlFetchUtilTest {

    private static final Predicate<InetAddress> ALLOW_ALL = address -> false;
    private static final String SMALL_OK = "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok";

    /** A certificate for the name "localhost" only, made on the fly so that no key is checked in. */
    private static SSLContext serverTls;
    private static SSLSocketFactory trustingTls;

    private final List<String> requests = new CopyOnWriteArrayList<>();
    private ServerSocket server;

    @BeforeAll
    static void createCertificate(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("localhost.p12");
        String password = "test-only";
        Process keytool = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "keytool").toString(),
                "-genkeypair", "-alias", "localhost", "-keyalg", "EC", "-validity", "1",
                "-dname", "CN=localhost", "-ext", "SAN=dns:localhost",
                "-keystore", file.toString(), "-storetype", "PKCS12", "-storepass", password)
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        assertThat(keytool.waitFor()).isZero();

        KeyStore store = KeyStore.getInstance("PKCS12");
        try (InputStream in = Files.newInputStream(file)) {
            store.load(in, password.toCharArray());
        }
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, password.toCharArray());
        TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trust.init(store);
        serverTls = SSLContext.getInstance("TLS");
        serverTls.init(keys.getKeyManagers(), null, null);
        SSLContext client = SSLContext.getInstance("TLS");
        client.init(null, trust.getTrustManagers(), null);
        trustingTls = client.getSocketFactory();
    }

    @AfterEach
    void stopServer() throws IOException {
        if (server != null) server.close();
    }

    // ── which addresses count as public ──────────────────────────────────────

    @ParameterizedTest
    @ValueSource(strings = {
            "127.0.0.1", "::1", "0.0.0.0", "0.1.2.3", "10.0.0.1", "172.16.0.1", "192.168.1.1",
            "169.254.169.254", "224.0.0.1", "240.0.0.1", "192.0.0.1", "198.18.0.1", "198.19.255.255",
            "100.64.0.1", "100.127.255.255",
            "fc00::1", "fdff::1", "fe80::1", "ff02::1",
            // IPv4 addresses hidden in IPv6: NAT64, 6to4, Teredo, mapped
            "64:ff9b::a9fe:a9fe", "2002:a9fe:a9fe::1", "2001::1", "::ffff:10.0.0.1",
    })
    void blocksAddressesThatAreNotPublic(String address) throws IOException {
        assertThat(UrlFetchUtil.isPrivate(InetAddress.getByName(address))).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "8.8.8.8", "93.184.216.34", "100.63.255.255", "100.128.0.1", "198.17.255.255", "198.20.0.1",
            "192.0.1.1", "223.255.255.255", "2606:4700:4700::1111", "2001:4860:4860::8888",
    })
    void allowsPublicAddresses(String address) throws IOException {
        assertThat(UrlFetchUtil.isPrivate(InetAddress.getByName(address))).isFalse();
    }

    // ── plain HTTP ───────────────────────────────────────────────────────────

    @Test
    void connectsToTheAddressItChecked() throws IOException {
        int port = serve(SMALL_OK);
        // A name that does not resolve: the request only arrives if the checked address is used.
        UrlFetchUtil.Lookup onlyHere = host -> new InetAddress[] {
                InetAddress.getByAddress(host, new byte[] {127, 0, 0, 1})};

        byte[] body = UrlFetchUtil.fetch("http://pinned.invalid:" + port + "/a.png?size=1", 10,
                Duration.ofSeconds(5), ALLOW_ALL, onlyHere, trustingTls);

        assertThat(new String(body, UTF_8)).isEqualTo("ok");
        assertThat(requests).singleElement().asString()
                .startsWith("GET /a.png?size=1 HTTP/1.1\r\n")
                .contains("\r\nHost: pinned.invalid:" + port + "\r\n");
    }

    @Test
    void doesNotAskAgainWhenTheServerHangsUp() throws IOException {
        int port = serve("");
        AtomicInteger lookups = new AtomicInteger();
        UrlFetchUtil.Lookup counting = host -> {
            lookups.incrementAndGet();
            return InetAddress.getAllByName(host);
        };

        assertThatThrownBy(() -> UrlFetchUtil.fetch(http(port), 10, Duration.ofSeconds(5), ALLOW_ALL,
                counting, trustingTls)).isInstanceOf(IOException.class);

        assertThat(requests).hasSize(1);
        assertThat(lookups).hasValue(1);
    }

    @Test
    void keepsLineBreaksInTheUrlOutOfTheRequestHeaders() throws IOException {
        int port = serve(SMALL_OK);

        fetch("http://127.0.0.1:" + port + "/a b\r\nX-Injected: 1", 10, ALLOW_ALL);

        assertThat(requests).singleElement().asString()
                .startsWith("GET /a%20b%0D%0AX-Injected:%201 HTTP/1.1\r\n");
    }

    @Test
    void cutsTheBodyOneByteAfterTheLimit() throws IOException {
        int port = serve("HTTP/1.1 200 OK\r\nContent-Length: 100\r\nConnection: close\r\n\r\n" + "x".repeat(100));

        assertThat(fetch(http(port), 10, ALLOW_ALL)).hasSize(11);
    }

    @Test
    void readsAChunkedBody() throws IOException {
        int port = serve("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n"
                + "4\r\nWiki\r\n5;name=value\r\npedia\r\n0\r\n\r\n");

        assertThat(new String(fetch(http(port), 100, ALLOW_ALL), UTF_8)).isEqualTo("Wikipedia");
    }

    @Test
    void readsABodyThatEndsWithTheConnection() throws IOException {
        int port = serve("HTTP/1.0 200 OK\r\n\r\nuntil close");

        assertThat(new String(fetch(http(port), 100, ALLOW_ALL), UTF_8)).isEqualTo("until close");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SSH-2.0-OpenSSH_9.6\r\n",
            "HTTP/1.1 200 OK\r\nContent-Length: 100\r\n\r\nshort",
            "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\nA\r\nab",
            "HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\nnot-a-size\r\n",
            "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n",
    })
    void rejectsBrokenAndFailedResponses(String response) throws IOException {
        int port = serve(response);

        assertThatThrownBy(() -> fetch(http(port), 1000, ALLOW_ALL)).isInstanceOf(IOException.class);
    }

    @Test
    void saysInItsOwnWordsWhyAFetchFailed() throws IOException {
        int port = serve("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n");

        assertThatThrownBy(() -> fetch(http(port), 1000, ALLOW_ALL))
                .isInstanceOf(UrlFetchUtil.FetchException.class)
                .hasMessage("HTTP 404 fetching URL");
    }

    @Test
    void rejectsAnEndlessResponseHeader() throws IOException {
        int port = serve("HTTP/1.1 200 OK\r\nX-Long: " + "a".repeat(100_000) + "\r\n\r\n");

        assertThatThrownBy(() -> fetch(http(port), 1000, ALLOW_ALL)).isInstanceOf(IOException.class);
    }

    // ── redirects ────────────────────────────────────────────────────────────

    @Test
    void checksTheTargetOfARedirect() throws IOException {
        int port = serve("HTTP/1.1 302 Found\r\nLocation: http://169.254.169.254/\r\nContent-Length: 0\r\n\r\n");

        assertThatThrownBy(() -> fetch(http(port), 10, InetAddress::isLinkLocalAddress))
                .isInstanceOf(SecurityException.class);
    }

    @Test
    void refusesARedirectToAnotherScheme() throws IOException {
        int port = serve("HTTP/1.1 302 Found\r\nLocation: file:///etc/hostname\r\nContent-Length: 0\r\n\r\n");

        assertThatThrownBy(() -> fetch(http(port), 10, ALLOW_ALL)).isInstanceOf(SecurityException.class);
    }

    // ── time limit ───────────────────────────────────────────────────────────

    @Test
    void givesUpOnHeadersThatTrickleIn() throws IOException {
        int port = drip("HTTP/1.1 200 OK\r\nX-Slow: ");

        assertGivesUp(http(port));
    }

    @Test
    void givesUpOnABodyThatTricklesIn() throws IOException {
        int port = drip("HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\n");

        assertGivesUp(http(port));
    }

    @Test
    void givesUpOnAServerThatGoesSilent() throws IOException {
        int port = stall("HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\n");

        assertGivesUp(http(port));
    }

    // ── HTTPS ────────────────────────────────────────────────────────────────

    @Test
    void fetchesOverTls() throws IOException {
        int port = serveTls(SMALL_OK);

        assertThat(new String(fetch("https://localhost:" + port + "/", 10, ALLOW_ALL), UTF_8)).isEqualTo("ok");
    }

    @Test
    void refusesACertificateForAnotherName() throws IOException {
        int port = serveTls(SMALL_OK);

        assertThatThrownBy(() -> fetch("https://127.0.0.1:" + port + "/", 10, ALLOW_ALL))
                .isInstanceOf(IOException.class);
        assertThat(requests).noneMatch(request -> request.startsWith("GET"));
    }

    @Test
    void refusesANameThatMovedToABlockedAddressAfterTheCheck() throws Exception {
        int port = serve("");
        // The check sees a public address, the connection then resolves "localhost" to loopback.
        UrlFetchUtil.Lookup looksPublic = host -> new InetAddress[] {InetAddress.getByName("93.184.216.34")};

        assertThatThrownBy(() -> UrlFetchUtil.fetch("https://localhost:" + port + "/", 10, Duration.ofSeconds(5),
                UrlFetchUtil::isPrivate, looksPublic, trustingTls)).isInstanceOf(SecurityException.class);

        for (int i = 0; i < 50 && requests.isEmpty(); i++) Thread.sleep(100);
        assertThat(requests).containsExactly("");
    }

    @Test
    void givesUpOnATlsBodyThatTricklesIn() throws IOException {
        int port = start(tlsSocket(), "HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\n", Then.DRIP);

        assertGivesUp("https://localhost:" + port + "/");
    }

    @Test
    void givesUpOnATlsServerThatGoesSilent() throws IOException {
        int port = start(tlsSocket(), "HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\n", Then.STALL);

        assertGivesUp("https://localhost:" + port + "/");
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private byte[] fetch(String url, long maxBytes, Predicate<InetAddress> blocked) throws IOException {
        return UrlFetchUtil.fetch(url, maxBytes, Duration.ofSeconds(5), blocked, InetAddress::getAllByName,
                trustingTls);
    }

    private void assertGivesUp(String url) {
        assertTimeoutPreemptively(Duration.ofSeconds(8), () -> assertThatThrownBy(() -> UrlFetchUtil.fetch(url,
                1000, Duration.ofSeconds(1), ALLOW_ALL, InetAddress::getAllByName, trustingTls))
                .isInstanceOf(IOException.class));
    }

    private static String http(int port) {
        return "http://127.0.0.1:" + port + "/image.png";
    }

    private enum Then { CLOSE, DRIP, STALL }

    /** Answers each request with the given bytes and closes. */
    private int serve(String response) throws IOException {
        return start(plainSocket(), response, Then.CLOSE);
    }

    private int serveTls(String response) throws IOException {
        return start(tlsSocket(), response, Then.CLOSE);
    }

    /** Sends the start of a response and then one byte every 100 ms until the client goes away. */
    private int drip(String head) throws IOException {
        return start(plainSocket(), head, Then.DRIP);
    }

    /** Sends the start of a response and then nothing. */
    private int stall(String head) throws IOException {
        return start(plainSocket(), head, Then.STALL);
    }

    private static ServerSocket plainSocket() throws IOException {
        return new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
    }

    private static ServerSocket tlsSocket() throws IOException {
        return serverTls.getServerSocketFactory().createServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
    }

    private int start(ServerSocket socket, String response, Then then) {
        server = socket;
        Thread thread = new Thread(() -> {
            while (!socket.isClosed()) {
                try (Socket client = socket.accept()) {
                    client.setSoTimeout(3000);
                    byte[] buffer = new byte[4096];
                    int read;
                    try {
                        read = client.getInputStream().read(buffer);
                    } catch (IOException nothingArrived) {
                        read = -1;
                    }
                    requests.add(read < 0 ? "" : new String(buffer, 0, read, ISO_8859_1));
                    OutputStream out = client.getOutputStream();
                    out.write(response.getBytes(ISO_8859_1));
                    out.flush();
                    if (then == Then.STALL) Thread.sleep(30_000);
                    while (then == Then.DRIP) {
                        Thread.sleep(100);
                        out.write('a');
                        out.flush();
                    }
                } catch (IOException | InterruptedException ignored) {
                    // the client or the test closed the connection
                }
            }
        });
        thread.setDaemon(true);
        thread.start();
        return socket.getLocalPort();
    }
}
