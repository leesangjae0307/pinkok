package com.example.pinkok_backend.storage;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;

/**
 * Cloud Storage 서명된 URL(V4, HMAC 키) 만들기. 비공개 버킷의 파일을 정해진 시간 동안만 열 수 있는 주소다.
 *
 * <p>서비스 계정의 HMAC 키(접근 ID + 비밀값)로 서버 안에서 바로 계산한다. 외부 호출이 없어서 주소 하나에 1ms 도 걸리지 않는다.
 * 방식: https://cloud.google.com/storage/docs/authentication/signatures
 *
 * <p>서명 시각을 {@code windowSeconds} 단위(기본 1시간)로 맞춘다. 같은 파일은 그 시간 동안 같은 주소가 나가므로,
 * 폰이 주소를 기준으로 캐시해 둔 사진을 다시 받지 않는다. 대신 실제 남은 유효시간은
 * {@code ttlSeconds - windowSeconds} 이상 {@code ttlSeconds} 이하가 된다.
 */
class GcsUrlSigner {

    static final String HOST = "storage.googleapis.com";
    private static final String ALGORITHM = "GOOG4-HMAC-SHA256";
    /** V4 서명 주소의 최대 유효시간 (7일) */
    private static final long MAX_TTL_SECONDS = 604_800L;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DATE_TIME =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

    private final String accessId;
    private final byte[] secretKey;
    private final long ttlSeconds;
    private final long windowSeconds;
    private final Clock clock;

    GcsUrlSigner(String accessId, String secret, long ttlSeconds, long windowSeconds, Clock clock) {
        if (accessId == null || accessId.isBlank() || secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("HMAC 접근 ID 와 비밀값이 필요합니다.");
        }
        if (ttlSeconds <= 0 || ttlSeconds > MAX_TTL_SECONDS) {
            throw new IllegalArgumentException("서명 주소 유효시간은 1초 이상 7일 이하여야 합니다: " + ttlSeconds);
        }
        if (windowSeconds <= 0 || windowSeconds >= ttlSeconds) {
            throw new IllegalArgumentException("서명 시각 단위는 유효시간보다 짧아야 합니다: " + windowSeconds);
        }
        this.accessId = accessId.trim();
        this.secretKey = ("GOOG4" + secret.trim()).getBytes(StandardCharsets.UTF_8);
        this.ttlSeconds = ttlSeconds;
        this.windowSeconds = windowSeconds;
        this.clock = clock;
    }

    /**
     * @param bucket     버킷 이름
     * @param objectName 버킷 안의 경로 (예: 2026/11/3f9a….jpg)
     * @return 서명된 GET 주소
     */
    String sign(String bucket, String objectName) {
        long now = clock.instant().getEpochSecond();
        Instant signedAt = Instant.ofEpochSecond(now - Math.floorMod(now, windowSeconds));
        String date = DATE.format(signedAt);
        String dateTime = DATE_TIME.format(signedAt);
        String scope = date + "/auto/storage/goog4_request";

        String canonicalUri = "/" + bucket + "/" + encode(objectName, true);
        Map<String, String> query = new TreeMap<>();
        query.put("X-Goog-Algorithm", ALGORITHM);
        query.put("X-Goog-Credential", accessId + "/" + scope);
        query.put("X-Goog-Date", dateTime);
        query.put("X-Goog-Expires", Long.toString(ttlSeconds));
        query.put("X-Goog-SignedHeaders", "host");
        StringJoiner canonicalQuery = new StringJoiner("&");
        query.forEach((key, value) -> canonicalQuery.add(encode(key, false) + "=" + encode(value, false)));

        String canonicalRequest = "GET\n"
                + canonicalUri + "\n"
                + canonicalQuery + "\n"
                + "host:" + HOST + "\n"
                + "\n"
                + "host\n"
                + "UNSIGNED-PAYLOAD";
        String stringToSign = ALGORITHM + "\n" + dateTime + "\n" + scope + "\n" + hex(sha256(canonicalRequest));

        byte[] key = hmac(secretKey, date);
        key = hmac(key, "auto");
        key = hmac(key, "storage");
        key = hmac(key, "goog4_request");
        String signature = hex(hmac(key, stringToSign));

        return "https://" + HOST + canonicalUri + "?" + canonicalQuery + "&X-Goog-Signature=" + signature;
    }

    /** RFC 3986 방식. 영문·숫자·{@code -._~} 만 그대로 두고(경로면 {@code /} 도) 나머지는 %XX 로 바꾼다. */
    static String encode(String value, boolean keepSlash) {
        StringBuilder out = new StringBuilder();
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            char c = (char) (b & 0xFF);
            boolean unreserved = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~';
            if (unreserved || (keepSlash && c == '/')) {
                out.append(c);
            } else {
                out.append('%').append(String.format("%02X", b & 0xFF));
            }
        }
        return out.toString();
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] hmac(byte[] key, String text) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(text.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] bytes) {
        return HexFormat.of().formatHex(bytes);
    }
}
