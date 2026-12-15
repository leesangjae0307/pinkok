package com.example.pinkok_backend.security;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.List;

/**
 * 요청을 보낸 사람의 IP.
 *
 * <p>Cloud Run 앞단(Google 프런트엔드)은 {@code X-Forwarded-For} 의 <b>맨 뒤</b>에 자기에게 접속한 IP 를 덧붙인다.
 * run.app 으로 바로 들어오면 그게 사용자 IP 지만, {@code api.pinkok-app.com} 은 Firebase Hosting(Fastly → Google 중계)을
 * 거쳐 들어오므로 맨 뒤 값이 요청마다 바뀌는 중계 서버 IP 가 된다. 그래서 뒤에서부터 읽으면서 믿을 수 있는 중계 서버
 * 대역({@code app.trusted-proxies})에 드는 값은 건너뛰고, 처음 나오는 다른 값을 사용자 IP 로 쓴다.
 *
 * <p>클라이언트가 헤더를 지어내도 목록의 <b>앞쪽</b>에만 끼워 넣을 수 있으므로, 뒤에서부터 중계 서버만 건너뛰는 이 방식으로는
 * 결과를 바꿀 수 없다. 헤더가 없으면(로컬 실행 등) 연결 상대 주소를 쓴다.
 */
@Component
public class ClientIpResolver {

    private static final Logger log = LoggerFactory.getLogger(ClientIpResolver.class);

    /**
     * 기본 중계 서버 대역.
     * Firebase Hosting 이 Cloud Run 으로 넘길 때 쓰는 Google 대역과 Fastly 공개 대역(https://api.fastly.com/public-ip-list).
     */
    static final String DEFAULT_TRUSTED_PROXIES =
            "66.249.64.0/19,192.178.0.0/15,"
            + "23.235.32.0/20,43.249.72.0/22,90.98.0.0/17,90.98.128.0/18,103.244.50.0/24,103.245.222.0/23,"
            + "103.245.224.0/24,104.156.80.0/20,140.248.64.0/18,140.248.128.0/17,146.75.0.0/17,151.101.0.0/16,"
            + "157.52.64.0/18,167.82.0.0/17,167.82.128.0/20,167.82.160.0/20,167.82.224.0/20,172.111.64.0/18,"
            + "185.31.16.0/22,199.27.72.0/21,199.232.0.0/16,"
            + "2a04:4e40::/32,2a04:4e42::/31,2a04:4e44::/32";

    private final List<IpAddressMatcher> trustedProxies;

    public ClientIpResolver(@Value("${app.trusted-proxies:" + DEFAULT_TRUSTED_PROXIES + "}") String trustedProxies) {
        this.trustedProxies = Arrays.stream(trustedProxies.split(","))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .map(IpAddressMatcher::new)
                .toList();
    }

    public String resolve(HttpServletRequest request) {
        String resolved = pick(request);
        if (log.isDebugEnabled()) {
            // 앞단(Firebase Hosting 등)이 어떤 모양으로 헤더를 넘기는지 확인할 때만 켠다. 평소에는 꺼 둔다.
            log.debug("client ip: resolved={} remoteAddr={} X-Forwarded-For=[{}] Fastly-Client-IP=[{}] X-Real-IP=[{}] Forwarded=[{}]",
                    resolved, request.getRemoteAddr(), request.getHeader("X-Forwarded-For"),
                    request.getHeader("Fastly-Client-IP"), request.getHeader("X-Real-IP"), request.getHeader("Forwarded"));
        }
        return resolved;
    }

    private String pick(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwarded)) {
            List<String> hops = Arrays.stream(forwarded.split(","))
                    .map(String::trim)
                    .filter(StringUtils::hasText)
                    .toList();
            for (int i = hops.size() - 1; i >= 0; i--) {
                if (!isTrustedProxy(hops.get(i))) {
                    return hops.get(i);
                }
            }
            if (!hops.isEmpty()) {
                // 전부 중계 서버면 가장 앞(처음 받은 쪽)을 쓴다
                return hops.get(0);
            }
        }
        return request.getRemoteAddr();
    }

    private boolean isTrustedProxy(String ip) {
        for (IpAddressMatcher matcher : trustedProxies) {
            try {
                if (matcher.matches(ip)) {
                    return true;
                }
            } catch (IllegalArgumentException e) {
                // IP 형식이 아닌 값(지어낸 값 등)은 중계 서버가 아니다
                return false;
            }
        }
        return false;
    }
}
