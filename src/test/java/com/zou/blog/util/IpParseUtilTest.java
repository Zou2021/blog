package com.zou.blog.util;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class IpParseUtilTest {

    @Test
    void trustsNginxOverwrittenRealIpAndIgnoresForwardedFor() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Real-IP", "203.0.113.19");
        request.addHeader("X-Forwarded-For", "198.51.100.99, 203.0.113.19");

        assertThat(IpParseUtil.getIpAddr(request)).isEqualTo("203.0.113.19");
    }

    @Test
    void ignoresClientSuppliedProxyHeadersOnDirectConnections() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("198.51.100.7");
        request.addHeader("X-Real-IP", "203.0.113.19");
        request.addHeader("X-Forwarded-For", "192.0.2.44");

        assertThat(IpParseUtil.getIpAddr(request)).isEqualTo("198.51.100.7");
    }

    @Test
    void neverUsesForwardedForWithoutTheTrustedRealIpHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Forwarded-For", "192.0.2.44");

        assertThat(IpParseUtil.getIpAddr(request)).isEqualTo("127.0.0.1");
    }

    @Test
    void rejectsAmbiguousOrInvalidRealIpValues() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Real-IP", "203.0.113.19");
        request.addHeader("X-Real-IP", "192.0.2.44");

        assertThat(IpParseUtil.getIpAddr(request)).isEqualTo("127.0.0.1");

        MockHttpServletRequest invalid = new MockHttpServletRequest();
        invalid.setRemoteAddr("127.0.0.1");
        invalid.addHeader("X-Real-IP", "203.0.113.999");
        assertThat(IpParseUtil.getIpAddr(invalid)).isEqualTo("127.0.0.1");
    }
}
