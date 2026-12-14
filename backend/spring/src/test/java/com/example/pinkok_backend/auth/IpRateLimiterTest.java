package com.example.pinkok_backend.auth;

import com.example.pinkok_backend.security.IpRateLimiter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IpRateLimiterTest {

    @Test
    @DisplayName("한도까지는 허용하고 넘으면 막으며, 1분이 지나면 다시 센다")
    void limitsWithinAWindowAndResetsAfter() throws Exception {
        AtomicLong now = new AtomicLong(1_000);
        IpRateLimiter limiter = newLimiter(2, 2, 1_000, now);

        assertTrue(limiter.tryAcquireStrict("1.1.1.1"));
        assertTrue(limiter.tryAcquireStrict("1.1.1.1"));
        assertFalse(limiter.tryAcquireStrict("1.1.1.1"));
        assertTrue(limiter.tryAcquireStrict("2.2.2.2"), "다른 IP 는 따로 센다");

        now.addAndGet(59_999);
        assertFalse(limiter.tryAcquireStrict("1.1.1.1"), "아직 같은 창 안");

        now.addAndGet(1);
        assertTrue(limiter.tryAcquireStrict("1.1.1.1"), "1분이 지나 새 창");
    }

    @Test
    @DisplayName("1분 한도에 안 걸려도 1시간 한도를 넘으면 막고, 1시간이 지나면 다시 센다")
    void hourlyCapAppliesEvenIfMinuteLimitIsNotHit() throws Exception {
        AtomicLong now = new AtomicLong(0);
        IpRateLimiter limiter = newLimiter(100, 100, 5, now); // 엄격: 1분 100번, 1시간 5번

        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.tryAcquireStrict("1.1.1.1"), "시간당 5번까지");
            now.addAndGet(120_000); // 2분 간격이라 1분 한도에는 걸리지 않는다
        }
        assertFalse(limiter.tryAcquireStrict("1.1.1.1"), "6번째는 1시간 한도 초과");
        assertTrue(limiter.tryAcquireStrict("2.2.2.2"), "다른 IP 는 따로 센다");

        now.addAndGet(3_600_000);
        assertTrue(limiter.tryAcquireStrict("1.1.1.1"), "1시간이 지나 새 창");
    }

    @Test
    @DisplayName("일반 한도(이메일 인증번호 발송 등)는 엄격한 한도와 따로 센다")
    void generalAndStrictLimitsAreIndependent() throws Exception {
        AtomicLong now = new AtomicLong(0);
        IpRateLimiter limiter = newLimiter(3, 1, 1, now);

        assertTrue(limiter.tryAcquireStrict("1.1.1.1"));
        assertFalse(limiter.tryAcquireStrict("1.1.1.1"), "엄격한 한도는 1번");
        assertTrue(limiter.tryAcquire("1.1.1.1"), "일반 한도는 영향받지 않는다");
        assertTrue(limiter.tryAcquire("1.1.1.1"));
        assertTrue(limiter.tryAcquire("1.1.1.1"));
        assertFalse(limiter.tryAcquire("1.1.1.1"), "일반 한도는 3번");
    }

    /** 시계를 바꿔 끼울 수 있는 패키지 전용 생성자라, 테스트에서는 리플렉션으로 만든다. */
    private static IpRateLimiter newLimiter(int general, int strictPerMinute, int strictPerHour, AtomicLong clock) throws Exception {
        var constructor = IpRateLimiter.class.getDeclaredConstructor(int.class, int.class, int.class, java.util.function.LongSupplier.class);
        constructor.setAccessible(true);
        return constructor.newInstance(general, strictPerMinute, strictPerHour, (java.util.function.LongSupplier) clock::get);
    }
}
