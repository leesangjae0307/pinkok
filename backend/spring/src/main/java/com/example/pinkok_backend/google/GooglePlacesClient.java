package com.example.pinkok_backend.google;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Google Places API (New) 텍스트 검색만 담당하는 얇은 클라이언트. 해외 여행의 장소 검색·AI 추출 좌표 매칭에 쓴다.
 * (국내는 카카오맵 — {@link com.example.pinkok_backend.kakao.KakaoLocalApiClient})
 *
 * <p>키는 환경변수 {@code GOOGLE_PLACES_API_KEY} 로 받는다. 서버에서만 쓰는 키라 앱에는 들어가지 않는다.
 *
 * <p><b>비용:</b> 응답 필드(field mask)에 따라 요금 등급이 정해진다. 전화번호·평점 같은 Enterprise 필드는 받지 않고
 * Text Search Pro 등급 필드까지만 받는다.
 */
@Component
public class GooglePlacesClient {

    static final String SEARCH_TEXT_PATH = "/v1/places:searchText";

    /** Text Search Pro 등급까지만. 전화번호(nationalPhoneNumber)를 넣으면 Enterprise 로 올라간다 */
    static final String FIELD_MASK = String.join(",",
            "places.id", "places.displayName", "places.formattedAddress", "places.location",
            "places.types", "places.primaryType", "places.primaryTypeDisplayName",
            "places.addressComponents", "places.googleMapsUri", "nextPageToken");

    /** 한 번에 받을 수 있는 최대 결과 수 (API 상한) */
    public static final int MAX_PAGE_SIZE = 20;

    private final RestClient restClient;
    private final String apiKey;

    public GooglePlacesClient(
            @Value("${google.places.base-url:https://places.googleapis.com}") String baseUrl,
            @Value("${google.places.api-key:${GOOGLE_PLACES_API_KEY:}}") String apiKey,
            @Value("${google.places.connect-timeout-ms:3000}") long connectTimeoutMs,
            @Value("${google.places.read-timeout-ms:10000}") long readTimeoutMs) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
        this.apiKey = apiKey;
    }

    /** 검색 조건. regionCode(국가)·위치는 결과를 그쪽으로 치우치게 할 뿐, 밖의 결과를 막지는 않는다. */
    public record Query(String text, int pageSize, String pageToken, String regionCode,
                        Double biasLatitude, Double biasLongitude, Double biasRadiusMeters) {

        public static Query of(String text, int pageSize) {
            return new Query(text, pageSize, null, null, null, null, null);
        }

        public Query withPageToken(String token) {
            return new Query(text, pageSize, token, regionCode, biasLatitude, biasLongitude, biasRadiusMeters);
        }

        public Query withRegionCode(String code) {
            return new Query(text, pageSize, pageToken, code, biasLatitude, biasLongitude, biasRadiusMeters);
        }

        public Query withBias(double latitude, double longitude, double radiusMeters) {
            return new Query(text, pageSize, pageToken, regionCode, latitude, longitude, radiusMeters);
        }
    }

    public GoogleTextSearchResponse searchText(Query query) {
        if (!StringUtils.hasText(apiKey)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "구글 Places API 키가 설정되지 않았습니다. GOOGLE_PLACES_API_KEY 환경변수를 확인하세요.");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("textQuery", query.text());
        body.put("languageCode", "ko");
        body.put("pageSize", Math.max(1, Math.min(query.pageSize(), MAX_PAGE_SIZE)));
        if (StringUtils.hasText(query.pageToken())) {
            body.put("pageToken", query.pageToken());
        }
        if (StringUtils.hasText(query.regionCode())) {
            body.put("regionCode", query.regionCode());
        }
        if (query.biasLatitude() != null && query.biasLongitude() != null) {
            body.put("locationBias", Map.of("circle", Map.of(
                    "center", Map.of("latitude", query.biasLatitude(), "longitude", query.biasLongitude()),
                    "radius", query.biasRadiusMeters() == null ? 50000.0 : Math.min(query.biasRadiusMeters(), 50000.0))));
        }
        try {
            return restClient.post()
                    .uri(SEARCH_TEXT_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Goog-Api-Key", apiKey)
                    .header("X-Goog-FieldMask", FIELD_MASK)
                    .body(body)
                    .retrieve()
                    .body(GoogleTextSearchResponse.class);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "구글 장소 검색 호출에 실패했습니다.", e);
        }
    }
}
