package com.github.kyanbrix.restapi.utils;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ClientIpTest {

    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        request.setRemoteAddr("9.9.9.9");
    }

    @Test
    void usesRemoteAddrByDefault() {
        assertThat(ClientIp.resolve(request, "")).isEqualTo("9.9.9.9");
    }

    @Test
    void ignoresHeaderWhenNotConfigured() {
        // A user can send this header themselves; it must only be trusted when configured (behind Cloudflare)
        request.addHeader("CF-Connecting-IP", "1.2.3.4");

        assertThat(ClientIp.resolve(request, "")).isEqualTo("9.9.9.9");
    }

    @Test
    void usesConfiguredHeaderFirstValue() {
        request.addHeader("X-Forwarded-For", " 1.2.3.4 , 5.6.7.8");

        assertThat(ClientIp.resolve(request, "X-Forwarded-For")).isEqualTo("1.2.3.4");
    }

    @Test
    void fallsBackWhenConfiguredHeaderMissing() {
        assertThat(ClientIp.resolve(request, "CF-Connecting-IP")).isEqualTo("9.9.9.9");
    }
}
