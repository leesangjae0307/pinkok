package com.example.pinkok_backend.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GcsUrlSignerTest {

    private static GcsUrlSigner signerAt(String instant) {
        return new GcsUrlSigner("GOOG1EXAMPLEACCESSID", "test-secret", 86400, 3600,
                Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }

    @Test
    @DisplayName("V4 HMAC 서명 주소 모양: 경로 방식, 서명 시각은 정시로 맞춤, 24시간 유효")
    void format() {
        String url = signerAt("2026-12-22T05:41:07Z").sign("pinkok-files", "2026/11/abc.jpg");

        assertThat(url).startsWith("https://storage.googleapis.com/pinkok-files/2026/11/abc.jpg?");
        assertThat(url).contains("X-Goog-Algorithm=GOOG4-HMAC-SHA256");
        assertThat(url).contains("X-Goog-Credential=GOOG1EXAMPLEACCESSID%2F20261222%2Fauto%2Fstorage%2Fgoog4_request");
        assertThat(url).contains("X-Goog-Date=20261222T050000Z");
        assertThat(url).contains("X-Goog-Expires=86400");
        assertThat(url).contains("X-Goog-SignedHeaders=host");
        assertThat(url).matches(".*&X-Goog-Signature=[0-9a-f]{64}$");
    }

    @Test
    @DisplayName("같은 시간 안에서는 같은 주소 (폰 캐시 유지), 시간이 바뀌면 새 주소")
    void stableWithinWindow() {
        String a = signerAt("2026-12-22T05:00:00Z").sign("b", "x.jpg");
        String b = signerAt("2026-12-22T05:59:59Z").sign("b", "x.jpg");
        String c = signerAt("2026-12-22T06:00:00Z").sign("b", "x.jpg");

        assertThat(a).isEqualTo(b);
        assertThat(c).isNotEqualTo(a);
        assertThat(signerAt("2026-12-22T05:10:00Z").sign("b", "y.jpg")).isNotEqualTo(a);
    }

    @Test
    @DisplayName("비밀값이 다르면 서명이 다르다")
    void secretMatters() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-22T05:00:00Z"), ZoneOffset.UTC);
        String a = new GcsUrlSigner("id", "secret-a", 86400, 3600, clock).sign("b", "x.jpg");
        String b = new GcsUrlSigner("id", "secret-b", 86400, 3600, clock).sign("b", "x.jpg");
        assertThat(a).isNotEqualTo(b);
    }

    @Test
    @DisplayName("경로 인코딩: / 는 그대로, 그 밖의 특수문자·한글은 %XX")
    void encoding() {
        assertThat(GcsUrlSigner.encode("2026/11/a b+한.jpg", true)).isEqualTo("2026/11/a%20b%2B%ED%95%9C.jpg");
        assertThat(GcsUrlSigner.encode("id/2026/auto", false)).isEqualTo("id%2F2026%2Fauto");
        assertThat(GcsUrlSigner.encode("A-z0_9.~", false)).isEqualTo("A-z0_9.~");
    }

    @Test
    @DisplayName("잘못된 설정은 서버가 뜰 때 바로 알린다")
    void invalidSettings() {
        Clock clock = Clock.systemUTC();
        assertThatThrownBy(() -> new GcsUrlSigner("", "s", 86400, 3600, clock)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GcsUrlSigner("id", "s", 700_000, 3600, clock)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GcsUrlSigner("id", "s", 3600, 3600, clock)).isInstanceOf(IllegalArgumentException.class);
    }
}
