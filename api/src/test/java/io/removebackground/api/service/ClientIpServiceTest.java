package io.removebackground.api.service;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientIpServiceTest {

    @Test
    void shouldUseRemoteAddrWhenNoForwardedHeader() {
        ClientIpService service = new ClientIpService("127.0.0.1,::1");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("198.51.100.10");

        assertEquals("198.51.100.10", service.resolve(request));
    }

    @Test
    void shouldUseForwardedHeaderFromTrustedProxy() {
        ClientIpService service = new ClientIpService("127.0.0.1,::1");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Forwarded-For", "203.0.113.77, 127.0.0.1");

        assertEquals("203.0.113.77", service.resolve(request));
    }

    @Test
    void shouldIgnoreForwardedHeaderFromUntrustedProxy() {
        ClientIpService service = new ClientIpService("127.0.0.1,::1");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("198.51.100.10");
        request.addHeader("X-Forwarded-For", "203.0.113.77");

        assertEquals("198.51.100.10", service.resolve(request));
    }
}
