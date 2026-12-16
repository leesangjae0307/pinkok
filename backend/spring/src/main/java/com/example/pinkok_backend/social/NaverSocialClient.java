package com.example.pinkok_backend.social;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;

/**
 * 네이버 로그인. 앱이 네이버 로그인 SDK 로 받은 <b>액세스 토큰</b>으로 {@code GET /v1/nid/me} 를 불러 사용자를 확인한다.
 *
 * <p>카카오(app_id)·구글(aud)과 달리, 이 토큰이 <b>우리 앱에 발급된 것인지</b>는 확인하지 않는다 - 프로필 조회 응답에
 * 발급 앱 정보가 없기 때문이다. 대신 {@code naver.client-id} 가 비어 있으면 503 으로 막아서, 네이버 개발자 센터에
 * 앱을 등록하기 전에는 열리지 않게 했다.
 *
 * <p>네이버는 이메일이 확인된 주소라고 보증하지 않으므로 {@code emailVerified} 는 항상 false 다
 * (이메일로 기존 계정을 엮거나 이메일을 계정에 저장하지 않는다).
 */
@Component
public class NaverSocialClient implements SocialAuthClient {

    private static final String SUCCESS = "00";

    private final RestClient restClient;
    private final String clientId;

    @Autowired
    public NaverSocialClient(
            @Value("${naver.api-base-url:https://openapi.naver.com}") String baseUrl,
            @Value("${naver.client-id:}") String clientId,
            @Value("${social.connect-timeout-ms:3000}") long connectTimeoutMs,
            @Value("${social.read-timeout-ms:5000}") long readTimeoutMs) {
        this(SocialHttp.restClient(baseUrl, connectTimeoutMs, readTimeoutMs), clientId);
    }

    NaverSocialClient(RestClient restClient, String clientId) {
        this.restClient = restClient;
        this.clientId = clientId;
    }

    @Override
    public SocialProfile verify(String accessToken) {
        if (!StringUtils.hasText(clientId)) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "네이버 로그인이 설정되지 않았습니다. NAVER_CLIENT_ID 환경변수를 확인하세요.");
        }

        JsonNode body = get("/v1/nid/me", accessToken);
        if (!SUCCESS.equals(text(body.path("resultcode")))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "네이버 인증에 실패했습니다. 다시 로그인해 주세요.");
        }

        JsonNode me = body.path("response");
        String uid = text(me.path("id"));
        if (uid == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "네이버 사용자 정보를 확인하지 못했습니다.");
        }
        String nickname = text(me.path("nickname"));
        if (nickname == null) {
            nickname = text(me.path("name"));
        }
        return new SocialProfile("NAVER", uid, text(me.path("email")), false, nickname);
    }

    private JsonNode get(String path, String accessToken) {
        try {
            JsonNode body = restClient.get()
                    .uri(path)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "네이버 응답이 비어 있습니다.");
            }
            return body;
        } catch (HttpClientErrorException e) {
            // 토큰 만료·위조 등은 4xx 로 온다
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "네이버 인증에 실패했습니다. 다시 로그인해 주세요.", e);
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "네이버 서버 호출에 실패했습니다.", e);
        }
    }

    private static String text(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        String value = node.asText();
        return StringUtils.hasText(value) ? value : null;
    }
}
