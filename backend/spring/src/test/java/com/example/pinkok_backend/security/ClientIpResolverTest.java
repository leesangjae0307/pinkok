package com.example.pinkok_backend.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ClientIpResolverTest {

    private final ClientIpResolver resolver = new ClientIpResolver(ClientIpResolver.DEFAULT_TRUSTED_PROXIES);

    private String resolve(String forwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("169.254.1.1");
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        return resolver.resolve(request);
    }

    @Test
    @DisplayName("run.app 으로 바로 들어오면 맨 뒤 값이 사용자 IP")
    void direct() {
        assertThat(resolve("211.204.26.31")).isEqualTo("211.204.26.31");
    }

    @Test
    @DisplayName("Firebase Hosting 을 거치면 Google 중계·Fastly 값을 건너뛴다")
    void behindFirebase() {
        assertThat(resolve("211.204.26.31, 66.249.82.167")).isEqualTo("211.204.26.31");
        assertThat(resolve("211.204.26.31, 192.178.14.9")).isEqualTo("211.204.26.31");
        assertThat(resolve("211.204.26.31, 151.101.2.10, 66.249.82.98")).isEqualTo("211.204.26.31");
    }

    @Test
    @DisplayName("앞쪽에 지어낸 값을 끼워 넣어도 결과가 바뀌지 않는다")
    void spoofedPrefixIgnored() {
        assertThat(resolve("1.2.3.4, 211.204.26.31, 66.249.82.167")).isEqualTo("211.204.26.31");
        assertThat(resolve("66.249.82.1, 211.204.26.31")).isEqualTo("211.204.26.31");
        assertThat(resolve("not-an-ip, 211.204.26.31, 66.249.82.167")).isEqualTo("211.204.26.31");
    }

    @Test
    @DisplayName("전부 중계 서버면 가장 앞 값, 헤더가 없으면 연결 상대 주소")
    void fallbacks() {
        assertThat(resolve("66.249.82.1, 192.178.14.9")).isEqualTo("66.249.82.1");
        assertThat(resolve(null)).isEqualTo("169.254.1.1");
        assertThat(resolve(" , ")).isEqualTo("169.254.1.1");
    }

    private String resolveConnection(String remoteAddr, String fastlyClientIp) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddr);
        if (fastlyClientIp != null) {
            request.addHeader("Fastly-Client-IP", fastlyClientIp);
        }
        return resolver.resolve(request);
    }

    @Test
    @DisplayName("운영 모양: Firebase 경유면 연결 주소가 Google 중계라 Fastly-Client-IP 를 쓴다")
    void firebase_usesFastlyClientIp() {
        assertThat(resolveConnection("66.249.82.231", "211.204.26.31")).isEqualTo("211.204.26.31");
        assertThat(resolveConnection("192.178.14.9", "211.204.26.31")).isEqualTo("211.204.26.31");
        assertThat(resolveConnection("66.249.82.231", "2001:db8::1")).isEqualTo("2001:db8::1");
    }

    @Test
    @DisplayName("운영 모양: run.app 으로 바로 오면서 Fastly-Client-IP 를 지어내도 무시한다")
    void direct_ignoresSpoofedFastlyClientIp() {
        assertThat(resolveConnection("211.204.26.31", "10.1.1.1")).isEqualTo("211.204.26.31");
        assertThat(resolveConnection("211.204.26.31", null)).isEqualTo("211.204.26.31");
    }

    @Test
    @DisplayName("Fastly-Client-IP 가 IP 형식이 아니면 쓰지 않는다 (도메인 이름 조회도 하지 않는다)")
    void fastlyClientIp_mustBeIpLiteral() {
        assertThat(resolveConnection("66.249.82.231", "ad.be")).isEqualTo("66.249.82.231");
        assertThat(resolveConnection("66.249.82.231", "evil.example.com")).isEqualTo("66.249.82.231");
        assertThat(resolveConnection("66.249.82.231", "")).isEqualTo("66.249.82.231");
        assertThat(resolveConnection("66.249.82.231", null)).isEqualTo("66.249.82.231");
    }

    @Test
    @DisplayName("IPv6 사용자 IP 도 그대로 쓴다")
    void ipv6() {
        assertThat(resolve("2001:db8::1, 2a04:4e42::10, 66.249.82.167")).isEqualTo("2001:db8::1");
    }
}
