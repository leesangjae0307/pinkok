package com.example.pinkok_backend.security;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;

/**
 * 요청을 보낸 사람의 IP.
 *
 * <p>운영(Cloud Run, {@code server.forward-headers-strategy=framework})에서 실제로 들어오는 모양 (2026-12-15 로그로 확인):
 * <ul>
 *   <li>run.app 으로 바로: 연결 주소(remoteAddr) = 사용자 IP. {@code X-Forwarded-For} 는 앞단 필터가 처리하고 지운다.
 *       지어낸 {@code X-Forwarded-For} 를 보내도 연결 주소는 바뀌지 않는다.</li>
 *   <li>{@code api.pinkok-app.com} (Firebase Hosting 경유): 연결 주소 = 요청마다 바뀌는 Google 중계 서버
 *       (66.249.x.x, 192.178.x.x). 사용자 IP 는 {@code Fastly-Client-IP} 에만 있고, 사용자가 이 헤더를 지어내 보내도
 *       Fastly 가 실제 접속 IP 로 덮어쓴다.</li>
 * </ul>
 * 그래서 먼저 연결 주소(또는 {@code X-Forwarded-For} 를 뒤에서부터 읽어 중계 서버 대역을 건너뛴 값)를 구하고,
 * 그 값이 중계 서버 대역({@code app.trusted-proxies})이면 {@code Fastly-Client-IP} 를 쓴다.
 * run.app 으로 바로 오면서 {@code Fastly-Client-IP} 를 지어내도 연결 주소가 중계 서버가 아니므로 무시된다.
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
        String resolved = fromConnection(request);
        if (isTrustedProxy(resolved)) {
            String fastlyClientIp = request.getHeader("Fastly-Client-IP");
            if (isIpLiteral(fastlyClientIp)) {
                resolved = fastlyClientIp.trim();
            }
        }
        if (log.isDebugEnabled()) {
            // 앞단(Firebase Hosting 등)이 어떤 모양으로 헤더를 넘기는지 확인할 때만 켠다. 평소에는 꺼 둔다.
            log.debug("client ip: resolved={} remoteAddr={} X-Forwarded-For=[{}] Fastly-Client-IP=[{}] X-Real-IP=[{}] Forwarded=[{}]",
                    resolved, request.getRemoteAddr(), request.getHeader("X-Forwarded-For"),
                    request.getHeader("Fastly-Client-IP"), request.getHeader("X-Real-IP"), request.getHeader("Forwarded"));
        }
        return resolved;
    }

    /** 연결 주소. X-Forwarded-For 가 남아 있으면(앞단 필터가 없을 때) 뒤에서부터 읽어 중계 서버 대역을 건너뛴다. */
    private String fromConnection(HttpServletRequest request) {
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

    /** 도메인 이름 등을 막고 IP 표기만 받는다 (DNS 조회가 일어나지 않게 글자부터 거른다). */
    private static boolean isIpLiteral(String value) {
        if (!StringUtils.hasText(value)) {
            return false;
        }
        String v = value.trim();
        boolean ipv4 = v.matches("\\d{1,3}(\\.\\d{1,3}){3}");
        boolean ipv6 = v.contains(":") && v.matches("[0-9a-fA-F:.]+");
        if (v.length() > 45 || !(ipv4 || ipv6)) {
            return false;
        }
        try {
            InetAddress.getByName(v);
            return true;
        } catch (UnknownHostException e) {
            return false;
        }
    }

    private boolean isTrustedProxy(String ip) {
        if (!StringUtils.hasText(ip)) {
            return false;
        }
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
