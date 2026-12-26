package io.removebackground.api.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.client.RestTemplate;

import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@TestPropertySource(properties = {
        "app.jwt.secret=test-jwt-secret-at-least-32-bytes-long-for-hs256",
        "app.storage.path=target/worker-request-test",
        "spring.mail.host=localhost",
        "spring.mail.username=test",
        "spring.mail.password=test",
})
class WorkerRequestTest {

    @Autowired
    RestTemplate restTemplate;

    /** The worker (uvicorn) loses the request body when the client offers an upgrade to HTTP/2. */
    @Test
    void offersNoProtocolUpgradeToTheWorker() throws Exception {
        var upgrade = new AtomicReference<String>("no request");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            upgrade.set(exchange.getRequestHeaders().getFirst("Upgrade"));
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try {
            restTemplate.postForEntity("http://127.0.0.1:" + server.getAddress().getPort() + "/process", "image", Void.class);
        } finally {
            server.stop(0);
        }

        assertThat(upgrade.get()).isNull();
    }
}
