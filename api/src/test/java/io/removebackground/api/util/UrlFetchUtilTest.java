package io.removebackground.api.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/** The fetch runs against a local server here, so these tests allow loopback explicitly. */
class UrlFetchUtilTest {

    private static final Predicate<InetAddress> ALLOW_ALL = address -> false;

    private ServerSocket server;

    @AfterEach
    void stopServer() throws IOException {
        if (server != null) server.close();
    }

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

    @Test
    void cutsTheBodyOneByteAfterTheLimit() throws IOException {
        String url = serve("HTTP/1.1 200 OK\r\nContent-Length: 100\r\nConnection: close\r\n\r\n" + "x".repeat(100));

        assertThat(UrlFetchUtil.fetch(url, 10, Duration.ofSeconds(5), ALLOW_ALL)).hasSize(11);
    }

    @Test
    void checksTheTargetOfARedirect() throws IOException {
        String url = serve("HTTP/1.1 302 Found\r\nLocation: http://169.254.169.254/\r\nContent-Length: 0\r\n\r\n");

        assertThatThrownBy(() -> UrlFetchUtil.fetch(url, 10, Duration.ofSeconds(5), InetAddress::isLinkLocalAddress))
                .isInstanceOf(SecurityException.class);
    }

    @Test
    void refusesARedirectToAnotherScheme() throws IOException {
        String url = serve("HTTP/1.1 302 Found\r\nLocation: file:///etc/hostname\r\nContent-Length: 0\r\n\r\n");

        assertThatThrownBy(() -> UrlFetchUtil.fetch(url, 10, Duration.ofSeconds(5), ALLOW_ALL))
                .isInstanceOf(SecurityException.class);
    }

    @Test
    void givesUpOnHeadersThatTrickleIn() throws IOException {
        String url = drip("HTTP/1.1 200 OK\r\nX-Slow: ");

        assertTimeoutPreemptively(Duration.ofSeconds(8), () ->
                assertThatThrownBy(() -> UrlFetchUtil.fetch(url, 1000, Duration.ofSeconds(1), ALLOW_ALL))
                        .isInstanceOf(IOException.class));
    }

    @Test
    void givesUpOnABodyThatTricklesIn() throws IOException {
        String url = drip("HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\n");

        assertTimeoutPreemptively(Duration.ofSeconds(8), () ->
                assertThatThrownBy(() -> UrlFetchUtil.fetch(url, 1000, Duration.ofSeconds(1), ALLOW_ALL))
                        .isInstanceOf(IOException.class));
    }

    /** Answers one request with the given bytes. */
    private String serve(String response) throws IOException {
        return start(response, false);
    }

    /** Sends the start of a response and then one byte every 100 ms until the client goes away. */
    private String drip(String head) throws IOException {
        return start(head, true);
    }

    private String start(String head, boolean dripForever) throws IOException {
        server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        Thread thread = new Thread(() -> {
            try (Socket client = server.accept()) {
                client.getInputStream().read(new byte[4096]);
                OutputStream out = client.getOutputStream();
                out.write(head.getBytes(StandardCharsets.US_ASCII));
                out.flush();
                while (dripForever) {
                    Thread.sleep(100);
                    out.write('a');
                    out.flush();
                }
            } catch (IOException | InterruptedException ignored) {
                // the client or the test closed the connection
            }
        });
        thread.setDaemon(true);
        thread.start();
        return "http://127.0.0.1:" + server.getLocalPort() + "/image.png";
    }
}
