package com.example.pinkok_backend.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class SignedFileUrlsTest {

    private static final String STORED = "https://storage.googleapis.com/pinkok-files/2026/11/abc.jpg";

    private final GcsUrlSigner signer = new GcsUrlSigner("GOOG1ID", "secret", 86400, 3600,
            Clock.fixed(Instant.parse("2026-12-22T05:41:07Z"), ZoneOffset.UTC));
    private final SignedFileUrls urls =
            new SignedFileUrls("pinkok-files", "https://storage.googleapis.com/pinkok-files/", signer);

    @Test
    @DisplayName("우리 버킷 주소만 서명하고, 서명 주소를 받으면 다시 원래 주소로 돌린다")
    void roundTrip() {
        String view = urls.toView(STORED);

        assertThat(view).startsWith(STORED + "?").contains("X-Goog-Signature=");
        assertThat(urls.toStored(view)).isEqualTo(STORED);
        assertThat(urls.toView(view)).isEqualTo(view); // 두 번 서명하지 않는다
        assertThat(urls.toStored(STORED)).isEqualTo(STORED);
    }

    @Test
    @DisplayName("다른 문자열은 건드리지 않는다")
    void othersUntouched() {
        for (String value : new String[]{"협재해수욕장", "https://www.youtube.com/watch?v=abc",
                "https://storage.googleapis.com/other-bucket/a.jpg", "https://storage.googleapis.com/pinkok-files/",
                "/files/2026/11/a.jpg", "", null}) {
            assertThat(urls.toView(value)).isEqualTo(value);
            assertThat(urls.toStored(value)).isEqualTo(value);
        }
        // 다른 버킷의 서명 주소도 그대로 둔다
        String other = "https://storage.googleapis.com/other-bucket/a.jpg?X-Goog-Signature=abc";
        assertThat(urls.toStored(other)).isEqualTo(other);
    }

    @Test
    @DisplayName("HMAC 키가 없으면 서명하지 않는다 (버킷이 공개일 때만)")
    void withoutSigner() {
        SignedFileUrls unsigned = new SignedFileUrls("pinkok-files", "https://storage.googleapis.com/pinkok-files", null);
        assertThat(unsigned.signingEnabled()).isFalse();
        assertThat(unsigned.toView(STORED)).isEqualTo(STORED);
    }

    @Test
    @DisplayName("CDN 주소를 쓰면 저장 주소는 CDN, 서명 주소는 storage.googleapis.com")
    void customBase() {
        SignedFileUrls cdn = new SignedFileUrls("pinkok-files", "https://cdn.pinkok-app.com/", signer);
        String view = cdn.toView("https://cdn.pinkok-app.com/2026/11/a.png");
        assertThat(view).startsWith("https://storage.googleapis.com/pinkok-files/2026/11/a.png?");
        assertThat(cdn.toStored(view)).isEqualTo("https://cdn.pinkok-app.com/2026/11/a.png");
    }

    record Media(String fileUrl, String thumbnailUrl, String placeName, List<String> photos, Map<String, String> extra) {
    }

    @Test
    @DisplayName("JSON 으로 내보낼 때 서명, 받을 때 서명 떼기 (필드·목록·맵 값 모두)")
    void jackson() {
        JsonMapper mapper = JsonMapper.builder().addModule(SignedFileUrlJackson.module(urls)).build();
        Media media = new Media(STORED, null, "협재", List.of(STORED), Map.of("cover", STORED));

        String json = mapper.writeValueAsString(media);
        assertThat(json).doesNotContain("\"" + STORED + "\"");
        assertThat(json).contains("협재");
        assertThat(json.split("X-Goog-Signature=").length - 1).isEqualTo(3);

        Media back = mapper.readValue(json, Media.class);
        assertThat(back).isEqualTo(media);
    }
}
