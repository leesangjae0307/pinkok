package com.example.pinkok_backend.auth;

import com.example.pinkok_backend.entity.User;
import com.example.pinkok_backend.repository.UserRepository;
import com.example.pinkok_backend.seed.AvatarSeeder;
import com.example.pinkok_backend.service.SocialAuthService;
import com.example.pinkok_backend.social.KakaoSocialClient;
import com.example.pinkok_backend.social.SocialProfile;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/** 실제로 커밋해야 확인할 수 있어 @Transactional 을 쓰지 않는다. */
@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext
class SocialDuplicateSignupTest {

    @Autowired
    SocialAuthService socialAuthService;
    @Autowired
    UserRepository userRepository;
    @Autowired
    AvatarSeeder avatarSeeder;

    @MockitoBean
    KakaoSocialClient kakao;

    @Test
    @DisplayName("같은 소셜 계정의 첫 로그인이 동시에 여러 번 와도 회원은 하나만 만들어진다")
    void concurrentFirstLogins_createOneAccount() throws Exception {
        avatarSeeder.seed();
        when(kakao.verify(anyString())).thenReturn(new SocialProfile("KAKAO", "race-1", null, false, "동시"));
        int requests = 6;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        try {
            List<Future<Long>> results = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return socialAuthService.login("kakao", "t").getUser().getId();
                }));
            }
            start.countDown();
            List<Long> ids = new ArrayList<>();
            for (Future<Long> result : results) {
                ids.add(result.get(30, TimeUnit.SECONDS));
            }
            assertEquals(1, ids.stream().distinct().count());
            assertEquals(1, userRepository.findAll().stream()
                    .filter(u -> "race-1".equals(u.getProviderUid())).count());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("이미 중복된 회원이 있으면 오류 대신 가장 먼저 만든 계정으로 로그인한다")
    void existingDuplicates_loginAsOldest() {
        Long oldest = userRepository.save(duplicate("kakao_dup00001")).getId();
        userRepository.save(duplicate("kakao_dup00002"));
        userRepository.save(duplicate("kakao_dup00003"));
        when(kakao.verify(anyString())).thenReturn(new SocialProfile("KAKAO", "dup-1", null, false, "중복"));

        assertEquals(oldest, socialAuthService.login("kakao", "t").getUser().getId());
    }

    private static User duplicate(String username) {
        User user = new User();
        user.setProvider("KAKAO");
        user.setProviderUid("dup-1");
        user.setUsername(username);
        user.setNickname("중복");
        user.setCreatedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        return user;
    }
}
