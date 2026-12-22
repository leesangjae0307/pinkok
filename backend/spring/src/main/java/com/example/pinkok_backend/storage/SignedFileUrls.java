package com.example.pinkok_backend.storage;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * 버킷 파일 주소를 "저장용(서명 없음)" 과 "응답용(서명 있음)" 사이에서 바꾼다.
 *
 * <ul>
 *   <li>DB 에는 늘 서명 없는 주소를 둔다. 예: {@code https://storage.googleapis.com/버킷/2026/11/abc.jpg}</li>
 *   <li>응답으로 나갈 때만 {@link #toView} 로 서명을 붙인다 (유효시간이 있는 주소).</li>
 *   <li>앱이 받은 서명 주소를 그대로 돌려보내면(기록 저장·프로필 사진 등) {@link #toStored} 로 서명을 떼고 받는다.
 *       떼지 않으면 같은 사진인데 주소가 달라서, 기록 수정 때 기존 사진을 지운 것으로 잘못 볼 수 있다.</li>
 * </ul>
 *
 * <p>HMAC 키가 설정되지 않았으면(signer 가 null) 서명하지 않고 그대로 내보낸다. 버킷이 공개일 때만 이렇게 둔다.
 */
public class SignedFileUrls {

    private final String bucket;
    /** 저장용 주소의 앞부분. 예: https://storage.googleapis.com/버킷/ */
    private final String storedBase;
    /** 서명 주소의 앞부분. 서명은 늘 storage.googleapis.com 주소로 만든다. */
    private final String signedBase;
    private final GcsUrlSigner signer;

    SignedFileUrls(String bucket, String storedBase, GcsUrlSigner signer) {
        this.bucket = bucket;
        this.storedBase = storedBase.endsWith("/") ? storedBase : storedBase + "/";
        this.signedBase = "https://" + GcsUrlSigner.HOST + "/" + bucket + "/";
        this.signer = signer;
    }

    public boolean signingEnabled() {
        return signer != null;
    }

    /** 응답용: 우리 버킷의 서명 없는 주소면 서명을 붙인다. 그 밖의 문자열은 그대로. */
    public String toView(String value) {
        if (signer == null || value == null || !value.startsWith(storedBase) || value.indexOf('?') >= 0) {
            return value;
        }
        String objectName = value.substring(storedBase.length());
        if (objectName.isEmpty()) {
            return value;
        }
        return signer.sign(bucket, objectName);
    }

    /** 저장용: 우리 버킷의 서명 주소면 서명(? 뒤)을 떼고 서명 없는 주소로 바꾼다. 그 밖의 문자열은 그대로. */
    public String toStored(String value) {
        if (value == null) {
            return null;
        }
        int query = value.indexOf('?');
        if (query < 0 || !value.contains("X-Goog-Signature=")) {
            return value;
        }
        String withoutQuery = value.substring(0, query);
        if (withoutQuery.startsWith(signedBase)) {
            String objectName = decode(withoutQuery.substring(signedBase.length()));
            return objectName.isEmpty() ? value : storedBase + objectName;
        }
        if (withoutQuery.startsWith(storedBase)) {
            return withoutQuery.length() == storedBase.length() ? value : withoutQuery;
        }
        return value;
    }

    private static String decode(String encoded) {
        return encoded.indexOf('%') < 0 ? encoded
                : URLDecoder.decode(encoded.replace("+", "%2B"), StandardCharsets.UTF_8);
    }
}
