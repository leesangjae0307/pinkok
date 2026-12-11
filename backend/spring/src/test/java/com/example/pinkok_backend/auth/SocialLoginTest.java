package com.example.pinkok_backend.auth;

import com.example.pinkok_backend.entity.User;
import com.example.pinkok_backend.repository.UserRepository;
import com.example.pinkok_backend.seed.AvatarSeeder;
import com.example.pinkok_backend.social.GoogleSocialClient;
import com.example.pinkok_backend.social.KakaoSocialClient;
import com.example.pinkok_backend.social.NaverSocialClient;
import com.example.pinkok_backend.social.SocialProfile;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 소셜 로그인 (제공자 확인은 가짜로 대신하고, 우리 쪽 계정 생성·토큰 발급·예외 처리를 확인한다). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SocialLoginTest {

    @Autowired
    MockMvc mockMvc;
    @Autowired
    UserRepository userRepository;
    @Autowired
    AvatarSeeder avatarSeeder;

    @MockitoBean
    KakaoSocialClient kakao;
    @MockitoBean
    GoogleSocialClient google;
    @MockitoBean
    NaverSocialClient naver;

    @BeforeEach
    void seedAvatars() {
        avatarSeeder.seed();
    }

    private MvcResult socialLogin(String provider, String token) throws Exception {
        return mockMvc.perform(post("/auth/social/" + provider)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andReturn();
    }

    private static SocialProfile kakaoProfile(String uid, String email, boolean verified, String nickname) {
        return new SocialProfile("KAKAO", uid, email, verified, nickname);
    }

    @Test
    @DisplayName("처음 로그인하면 계정이 자동으로 만들어지고 토큰이 발급된다 (newUser=true, 아이디·아바타 자동)")
    void firstLogin_createsAccount() throws Exception {
        when(kakao.verify("kakao-token")).thenReturn(kakaoProfile("1001", "k1@example.com", true, "카카오유저"));

        mockMvc.perform(post("/auth/social/kakao").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"kakao-token\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newUser").value(true))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.user.nickname").value("카카오유저"))
                .andExpect(jsonPath("$.user.email").value("k1@example.com"))
                .andExpect(jsonPath("$.user.username").value(org.hamcrest.Matchers.matchesPattern("^kakao_[0-9a-f]{8}$")))
                .andExpect(jsonPath("$.user.avatar.id").isNotEmpty());

        User saved = userRepository.findByProviderAndProviderUid("KAKAO", "1001").orElseThrow();
        org.junit.jupiter.api.Assertions.assertNull(saved.getPasswordHash());
    }

    @Test
    @DisplayName("같은 사람이 다시 로그인하면 같은 계정이고 newUser=false, 받은 토큰으로 내 정보도 조회된다")
    void secondLogin_sameAccount_andTokenWorks() throws Exception {
        when(kakao.verify(anyString())).thenReturn(kakaoProfile("1002", "k2@example.com", true, "두번째"));

        MvcResult first = socialLogin("kakao", "t1");
        MvcResult second = socialLogin("kakao", "t2");

        String body1 = first.getResponse().getContentAsString();
        String body2 = second.getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertEquals(
                ((Number) JsonPath.read(body1, "$.user.id")).longValue(),
                ((Number) JsonPath.read(body2, "$.user.id")).longValue());
        org.junit.jupiter.api.Assertions.assertEquals(false, JsonPath.read(body2, "$.newUser"));

        String accessToken = JsonPath.read(body2, "$.accessToken");
        mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nickname").value("두번째"));
    }

    @Test
    @DisplayName("소셜 로그인으로 받은 refresh 토큰으로도 토큰 갱신이 된다")
    void refreshTokenWorks() throws Exception {
        when(kakao.verify(anyString())).thenReturn(kakaoProfile("1003", "k3@example.com", true, "갱신"));
        String refresh = JsonPath.read(socialLogin("kakao", "t").getResponse().getContentAsString(), "$.refreshToken");

        mockMvc.perform(post("/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refresh + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    @DisplayName("이메일을 안 주거나 미인증이면 이메일 없는 계정으로 만들고, 그래도 로그인과 내 정보 조회가 된다")
    void noOrUnverifiedEmail_createsAccountWithoutEmail() throws Exception {
        when(kakao.verify("no-email")).thenReturn(kakaoProfile("2001", null, false, null));
        when(kakao.verify("unverified")).thenReturn(kakaoProfile("2002", "u@example.com", false, "미인증"));

        MvcResult a = socialLogin("kakao", "no-email");
        MvcResult b = socialLogin("kakao", "unverified");

        org.junit.jupiter.api.Assertions.assertEquals(200, a.getResponse().getStatus());
        org.junit.jupiter.api.Assertions.assertNull(userRepository.findByProviderAndProviderUid("KAKAO", "2001").orElseThrow().getEmail());
        org.junit.jupiter.api.Assertions.assertNull(userRepository.findByProviderAndProviderUid("KAKAO", "2002").orElseThrow().getEmail());
        // 닉네임을 못 받으면 기본 닉네임
        org.junit.jupiter.api.Assertions.assertEquals("여행자", JsonPath.read(a.getResponse().getContentAsString(), "$.user.nickname"));

        String token = JsonPath.read(b.getResponse().getContentAsString(), "$.accessToken");
        mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + token)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("같은 이메일의 일반 계정이 이미 있으면 자동으로 합치지 않고 409")
    void emailOfExistingLocalAccount_returns409() throws Exception {
        mockMvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"same@example.com\",\"username\":\"localuser1\",\"password\":\"pass1234\",\"nickname\":\"기존\"}"))
                .andExpect(status().isCreated());
        when(google.verify("g")).thenReturn(new SocialProfile("GOOGLE", "9001", "same@example.com", true, "구글"));

        mockMvc.perform(post("/auth/social/google").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"g\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("이미 가입된")))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("비밀번호")))
                .andExpect(jsonPath("$.errorCode").value("EMAIL_REGISTERED_WITH_OTHER_METHOD"))
                .andExpect(jsonPath("$.provider").value("LOCAL"));
    }

    @Test
    @DisplayName("카카오로 만든 계정의 이메일로 구글 로그인하면, 비밀번호가 아니라 카카오로 로그인하라고 알려준다")
    void emailOfKakaoAccount_tellsToUseKakao() throws Exception {
        when(kakao.verify("k")).thenReturn(kakaoProfile("7001", "both@example.com", true, "카카오"));
        when(google.verify("g")).thenReturn(new SocialProfile("GOOGLE", "9002", "both@example.com", true, "구글"));
        org.junit.jupiter.api.Assertions.assertEquals(200, socialLogin("kakao", "k").getResponse().getStatus());

        mockMvc.perform(post("/auth/social/google").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"g\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.provider").value("KAKAO"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("카카오 로그인")));
    }

    @Test
    @DisplayName("구글로 만든 계정은 같은 구글 계정으로 다시 들어오면 로그인되고, 응답과 /users/me 에 provider 가 있다")
    void googleAccount_loginsAgain_andExposesProvider() throws Exception {
        when(google.verify("g")).thenReturn(new SocialProfile("GOOGLE", "9003", "again@example.com", true, "구글"));
        MvcResult first = socialLogin("google", "g");
        MvcResult second = socialLogin("google", "g");

        org.junit.jupiter.api.Assertions.assertEquals(200, second.getResponse().getStatus());
        String body = second.getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertEquals(Boolean.FALSE, JsonPath.read(body, "$.newUser"));
        org.junit.jupiter.api.Assertions.assertEquals("GOOGLE", JsonPath.read(body, "$.user.provider"));
        org.junit.jupiter.api.Assertions.assertEquals(
                (Object) JsonPath.read(first.getResponse().getContentAsString(), "$.user.id"),
                (Object) JsonPath.read(body, "$.user.id"));

        String access = JsonPath.read(body, "$.accessToken");
        mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("GOOGLE"));
    }

    @Test
    @DisplayName("카카오와 구글은 사용자 ID 가 같아도 서로 다른 계정이다")
    void sameUidDifferentProviders_areDifferentUsers() throws Exception {
        when(kakao.verify(anyString())).thenReturn(kakaoProfile("5555", "a@example.com", true, "카"));
        when(google.verify(anyString())).thenReturn(new SocialProfile("GOOGLE", "5555", "b@example.com", true, "구"));

        long kakaoId = ((Number) JsonPath.read(socialLogin("kakao", "t").getResponse().getContentAsString(), "$.user.id")).longValue();
        long googleId = ((Number) JsonPath.read(socialLogin("google", "t").getResponse().getContentAsString(), "$.user.id")).longValue();

        org.junit.jupiter.api.Assertions.assertNotEquals(kakaoId, googleId);
    }

    @Test
    @DisplayName("탈퇴한(삭제 표시된) 계정은 소셜 로그인으로 못 들어온다 (401)")
    void deletedAccount_returns401() throws Exception {
        when(kakao.verify(anyString())).thenReturn(kakaoProfile("6001", "d@example.com", true, "탈퇴"));
        socialLogin("kakao", "t");
        User user = userRepository.findByProviderAndProviderUid("KAKAO", "6001").orElseThrow();
        user.setDeletedAt(LocalDateTime.now());
        userRepository.saveAndFlush(user);

        mockMvc.perform(post("/auth/social/kakao").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"t\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("제공자가 토큰을 거부하면 그 상태(401)를, 설정이 없으면 503 을 그대로 돌려주고 계정은 만들어지지 않는다")
    void providerErrors_arePassedThrough() throws Exception {
        when(kakao.verify("bad")).thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "카카오 인증에 실패했습니다."));
        when(google.verify("any")).thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "구글 로그인이 설정되지 않았습니다."));
        long before = userRepository.count();

        mockMvc.perform(post("/auth/social/kakao").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"bad\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("카카오 인증에 실패했습니다."));
        mockMvc.perform(post("/auth/social/google").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"any\"}"))
                .andExpect(status().isServiceUnavailable());

        org.junit.jupiter.api.Assertions.assertEquals(before, userRepository.count());
    }

    @Test
    @DisplayName("네이버 로그인 - 처음이면 계정이 만들어지고(아이디 naver_...), 이메일은 저장하지 않으며, 다시 오면 같은 계정")
    void naverLogin_createsAndReusesAccount() throws Exception {
        when(naver.verify("nv-token")).thenReturn(new SocialProfile("NAVER", "nv-777", "nv@naver.com", false, "네이버여행자"));

        MvcResult first = socialLogin("naver", "nv-token");
        org.junit.jupiter.api.Assertions.assertEquals(200, first.getResponse().getStatus());
        String body = first.getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertEquals(Boolean.TRUE, JsonPath.read(body, "$.newUser"));
        org.junit.jupiter.api.Assertions.assertEquals("네이버여행자", JsonPath.read(body, "$.user.nickname"));
        String username = JsonPath.read(body, "$.user.username");
        org.junit.jupiter.api.Assertions.assertTrue(username.startsWith("naver_"), username);

        User user = userRepository.findByProviderAndProviderUid("NAVER", "nv-777").orElseThrow();
        org.junit.jupiter.api.Assertions.assertNull(user.getEmail(), "네이버 이메일은 확인된 주소로 보지 않아 저장하지 않는다");

        MvcResult second = socialLogin("naver", "nv-token");
        org.junit.jupiter.api.Assertions.assertEquals(Boolean.FALSE, JsonPath.read(second.getResponse().getContentAsString(), "$.newUser"));
    }

    @Test
    @DisplayName("지원하지 않는 제공자는 400, token 이 비어 있으면 400, 로그인 없이 호출할 수 있다")
    void validation() throws Exception {
        mockMvc.perform(post("/auth/social/apple").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"t\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/auth/social/kakao").contentType(MediaType.APPLICATION_JSON).content("{\"token\":\"\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/auth/social/kakao").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("일반 로그인 응답에는 newUser=false 가 들어 있다 (기존 응답에 필드만 추가)")
    void normalLogin_hasNewUserFalse() throws Exception {
        mockMvc.perform(post("/auth/signup").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"plain@example.com\",\"username\":\"plainuser\",\"password\":\"pass1234\",\"nickname\":\"일반\"}"))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"plain@example.com\",\"password\":\"pass1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newUser").value(false));
    }

    @Test
    @DisplayName("소셜 계정에는 비밀번호가 없어서 이메일·비밀번호 로그인으로는 들어올 수 없다")
    void socialAccountCannotLoginWithPassword() throws Exception {
        when(kakao.verify(anyString())).thenReturn(kakaoProfile("7001", "nopw@example.com", true, "비번없음"));
        socialLogin("kakao", "t");

        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"nopw@example.com\",\"password\":\"anything1\"}"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- 소셜 계정 탈퇴

    private String kakaoAccessToken(String uid) throws Exception {
        when(kakao.verify("login-" + uid)).thenReturn(kakaoProfile(uid, null, false, "카카오유저"));
        return JsonPath.read(socialLogin("kakao", "login-" + uid).getResponse().getContentAsString(), "$.accessToken");
    }

    private MvcResult withdraw(String accessToken, String body) throws Exception {
        return mockMvc.perform(delete("/users/me").header("Authorization", "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
    }

    @Test
    @DisplayName("소셜 계정은 소셜 로그인을 다시 거쳐 받은 토큰으로 탈퇴하고, 같은 소셜로 다시 오면 새 계정이 된다")
    void socialWithdraw_withMatchingToken() throws Exception {
        String access = kakaoAccessToken("2001");
        Long userId = userRepository.findByProviderAndProviderUid("KAKAO", "2001").orElseThrow().getId();
        when(kakao.verify("confirm-token")).thenReturn(kakaoProfile("2001", null, false, "카카오유저"));

        org.assertj.core.api.Assertions.assertThat(
                withdraw(access, "{\"token\":\"confirm-token\"}").getResponse().getStatus()).isEqualTo(204);
        org.assertj.core.api.Assertions.assertThat(userRepository.findById(userId).orElseThrow().getDeletedAt()).isNotNull();

        // 탈퇴하면 소셜 ID 를 지워서, 같은 카카오로 다시 로그인하면 새 계정으로 가입된다
        MvcResult again = socialLogin("kakao", "login-2001");
        org.assertj.core.api.Assertions.assertThat(again.getResponse().getStatus()).isEqualTo(200);
        org.assertj.core.api.Assertions.assertThat((Boolean) JsonPath.read(again.getResponse().getContentAsString(), "$.newUser")).isTrue();
    }

    @Test
    @DisplayName("다른 사람의 소셜 토큰이면 400 + SOCIAL_ACCOUNT_MISMATCH, 계정은 그대로")
    void socialWithdraw_otherAccountsToken() throws Exception {
        String access = kakaoAccessToken("2002");
        when(kakao.verify("someone-elses")).thenReturn(kakaoProfile("9999", null, false, "남"));

        MvcResult result = withdraw(access, "{\"token\":\"someone-elses\"}");
        org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus()).isEqualTo(400);
        org.assertj.core.api.Assertions.assertThat(result.getResponse().getContentAsString()).contains("SOCIAL_ACCOUNT_MISMATCH");
        mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + access)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("소셜 토큰이 유효하지 않으면 401 이 아니라 400 + SOCIAL_TOKEN_INVALID")
    void socialWithdraw_invalidToken() throws Exception {
        String access = kakaoAccessToken("2003");
        when(kakao.verify("expired")).thenThrow(
                new ResponseStatusException(HttpStatus.UNAUTHORIZED, "카카오 인증에 실패했습니다. 다시 로그인해 주세요."));

        MvcResult result = withdraw(access, "{\"token\":\"expired\"}");
        org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus()).isEqualTo(400);
        org.assertj.core.api.Assertions.assertThat(result.getResponse().getContentAsString()).contains("SOCIAL_TOKEN_INVALID");
    }

    @Test
    @DisplayName("소셜 계정이 토큰 없이(비밀번호만) 보내면 400 - 무엇을 받을지는 서버가 가입 수단으로 정한다")
    void socialWithdraw_withoutToken_is400() throws Exception {
        String access = kakaoAccessToken("2004");
        org.assertj.core.api.Assertions.assertThat(
                withdraw(access, "{\"password\":\"anything\"}").getResponse().getStatus()).isEqualTo(400);
        org.assertj.core.api.Assertions.assertThat(withdraw(access, "{}").getResponse().getStatus()).isEqualTo(400);
        mockMvc.perform(get("/users/me").header("Authorization", "Bearer " + access)).andExpect(status().isOk());
    }
}
