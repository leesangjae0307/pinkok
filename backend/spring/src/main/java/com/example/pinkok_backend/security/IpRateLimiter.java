package com.example.pinkok_backend.security;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * IP 별 요청 횟수 제한 (고정 창). 일반 한도(1분 60번)와, 계정 존재 여부를 알려 주는 중복 확인용 엄격한 한도(1분 20번 + 1시간 120번)가 있다. 로그인 전에 열려 있는 이메일·아이디 중복 확인 API 를
 * 계정 존재 여부를 긁어 가는 데 쓰지 못하게 하려는 것이다.
 *
 * <p>서버 한 대의 메모리 안에서만 센다. Cloud Run 이 인스턴스를 여러 대 띄우면 대수만큼 한도가 늘어나지만,
 * 이 용도(남용 억제)에는 충분하다고 보고 외부 저장소는 쓰지 않았다.
 */
@Component
public class IpRateLimiter {

    private static final long MINUTE_MILLIS = 60_000L;
    private static final long HOUR_MILLIS = 3_600_000L;
    /** 창이 지난 항목을 한꺼번에 치우는 기준. 메모리가 끝없이 늘지 않게 한다. */
    private static final int CLEANUP_THRESHOLD = 10_000;

    private record Window(long startedAt, int count) {
    }

    /** 고정 창 하나(예: 1분에 20번). */
    private static final class FixedWindow {
        private final long windowMillis;
        private final int max;
        private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

        FixedWindow(long windowMillis, int max) {
            this.windowMillis = windowMillis;
            this.max = max;
        }

        boolean tryAcquire(String key, long now) {
            if (windows.size() > CLEANUP_THRESHOLD) {
                windows.entrySet().removeIf(entry -> now - entry.getValue().startedAt() >= windowMillis);
            }
            int[] count = new int[1];
            windows.compute(key, (k, window) -> {
                Window current = window == null || now - window.startedAt() >= windowMillis
                        ? new Window(now, 0)
                        : window;
                count[0] = current.count() + 1;
                return new Window(current.startedAt(), count[0]);
            });
            return count[0] <= max;
        }
    }

    /** 일반 한도 (이메일 인증번호 발송처럼 이미 쓰고 있는 곳). 1분 단위만 센다. */
    private final FixedWindow general;
    /** 엄격한 한도 (가입 중복 확인 - 계정이 있는지 알려 주는 API 라 더 좁게). */
    private final FixedWindow strictPerMinute;
    private final FixedWindow strictPerHour;
    private final LongSupplier clock;

    @Autowired
    public IpRateLimiter(@Value("${auth.rate-limit-per-minute:60}") int generalPerMinute,
                         @Value("${auth.check.rate-limit-per-minute:20}") int strictPerMinute,
                         @Value("${auth.check.rate-limit-per-hour:120}") int strictPerHour) {
        this(generalPerMinute, strictPerMinute, strictPerHour, System::currentTimeMillis);
    }

    IpRateLimiter(int generalPerMinute, int strictPerMinute, int strictPerHour, LongSupplier clock) {
        this.general = new FixedWindow(MINUTE_MILLIS, generalPerMinute);
        this.strictPerMinute = new FixedWindow(MINUTE_MILLIS, strictPerMinute);
        this.strictPerHour = new FixedWindow(HOUR_MILLIS, strictPerHour);
        this.clock = clock;
    }

    /** 일반 한도: 이번 요청을 허용하면 true. */
    public boolean tryAcquire(String key) {
        return general.tryAcquire(key, clock.getAsLong());
    }

    /** 엄격한 한도: 1분 한도나 1시간 한도 중 하나라도 넘으면 false. */
    public boolean tryAcquireStrict(String key) {
        long now = clock.getAsLong();
        boolean minuteOk = strictPerMinute.tryAcquire(key, now);
        boolean hourOk = strictPerHour.tryAcquire(key, now);
        return minuteOk && hourOk;
    }

    /** 일반 한도를 넘으면 429. */
    public void requireAllowed(String key) {
        if (!tryAcquire(key)) {
            throw tooMany();
        }
    }

    /** 엄격한 한도를 넘으면 429. */
    public void requireAllowedStrict(String key) {
        if (!tryAcquireStrict(key)) {
            throw tooMany();
        }
    }

    private static ResponseStatusException tooMany() {
        return new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요.");
    }
}
