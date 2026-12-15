package com.example.pinkok_backend.auth;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 중복 확인 API 의 IP 별 속도 제한. 한도를 3 으로 낮춘 별도 설정으로 확인한다. */
@SpringBootTest(properties = {"auth.check.rate-limit-per-minute=3", "auth.check.rate-limit-per-hour=1000"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountCheckRateLimitTest {

    @Autowired MockMvc mockMvc;

    @Test
    @DisplayName("같은 IP 가 한도를 넘으면 429, 다른 IP 는 영향이 없고, 이메일·아이디 확인이 한도를 같이 쓴다")
    void rateLimit_isPerIp() throws Exception {
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(get("/auth/check-email").param("email", "x" + i + "@pinkok.com")
                            .header("X-Forwarded-For", "10.0.0.1"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/auth/check-username").param("username", "limit_user")
                        .header("X-Forwarded-For", "10.0.0.1"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/auth/check-email").param("email", "y@pinkok.com")
                        .header("X-Forwarded-For", "10.0.0.1"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429));

        // 맨 앞 값은 클라이언트가 지어낼 수 있어서 쓰지 않는다 - 맨 뒤 값이 같으면 같은 IP 로 본다
        mockMvc.perform(get("/auth/check-email").param("email", "z@pinkok.com")
                        .header("X-Forwarded-For", "1.2.3.4, 10.0.0.1"))
                .andExpect(status().isTooManyRequests());

        // 다른 IP 는 따로 센다
        mockMvc.perform(get("/auth/check-email").param("email", "z@pinkok.com")
                        .header("X-Forwarded-For", "10.0.0.2"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Firebase Hosting 을 거쳐 중계 서버 IP 가 매번 달라도 같은 사용자로 센다")
    void rateLimit_behindFirebase() throws Exception {
        String[] proxies = {"66.249.82.167", "66.249.82.98", "192.178.14.9", "66.249.82.33"};
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/auth/check-username").param("username", "fb_user" + i)
                            .header("X-Forwarded-For", "10.0.0.9, " + proxies[i]))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/auth/check-username").param("username", "fb_user3")
                        .header("X-Forwarded-For", "10.0.0.9, " + proxies[3]))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    @DisplayName("운영 모양: 연결 주소가 매번 다른 Google 중계여도 Fastly-Client-IP 가 같으면 같은 사용자로 센다")
    void rateLimit_fastlyClientIp() throws Exception {
        String[] proxies = {"66.249.82.231", "66.249.82.196", "192.178.14.9", "66.249.82.103"};
        for (int i = 0; i < 3; i++) {
            final String proxy = proxies[i];
            mockMvc.perform(get("/auth/check-username").param("username", "fc_user" + i)
                            .with(r -> { r.setRemoteAddr(proxy); return r; })
                            .header("Fastly-Client-IP", "10.0.0.20"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/auth/check-username").param("username", "fc_user3")
                        .with(r -> { r.setRemoteAddr(proxies[3]); return r; })
                        .header("Fastly-Client-IP", "10.0.0.20"))
                .andExpect(status().isTooManyRequests());
    }
}
