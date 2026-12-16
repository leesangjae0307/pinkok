package com.example.pinkok_backend.social;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * 소셜 로그인 토큰 확인용 HTTP 클라이언트.
 *
 * <p>타임아웃이 없으면 제공자 서버에 연결이 안 될 때 리눅스 TCP 연결 대기(약 127초)만큼 요청이 멈추고,
 * 그동안 앱은 응답을 못 받아 "인터넷 연결을 확인해 주세요" 를 띄우며 서버 스레드도 붙잡힌다.
 * 연결·응답 대기에 상한을 두어, 실패하면 몇 초 안에 502 로 돌려준다.
 */
final class SocialHttp {

    private SocialHttp() {
    }

    static RestClient restClient(String baseUrl, long connectTimeoutMs, long readTimeoutMs) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }
}
