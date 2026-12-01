package com.example.pinkok_backend.auth;

import com.example.pinkok_backend.entity.EmailVerification;
import com.example.pinkok_backend.repository.EmailVerificationRepository;
import com.example.pinkok_backend.repository.UserRepository;
import com.example.pinkok_backend.service.SignupCodeMailer;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 회원가입 이메일 인증 (인증이 아직 필수가 아닌 기본 설정). 필수로 켠 경우는 {@link EmailVerificationRequiredTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class EmailVerificationTest {

    static final String EMAIL = "new@pinkok.com";

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired EmailVerificationRepository verificationRepository;

    @MockitoBean SignupCodeMailer mailer;

    @BeforeEach
    void setUp() {
        verificationRepository.deleteAll();
        userRepository.deleteAll();
    }

    // ---------------------------------------------------------------- 도우미

    static String json(String... kv) {
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < kv.length; i += 2) {
            if (i > 0) sb.append(',');
            sb.append('"').append(kv[i]).append("\":\"").append(kv[i + 1]).append('"');
        }
        return sb.append('}').toString();
    }

    static String signupBody(String email, String username, String token) {
        return token == null
                ? json("email", email, "username", username, "password", "pass1234", "nickname", "새친구")
                : json("email", email, "username", username, "password", "pass1234", "nickname", "새친구",
                "verificationToken", token);
    }

    private MvcResult post(String url, String content) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url)
                .contentType(MediaType.APPLICATION_JSON).content(content)).andReturn();
    }

    /** 인증번호를 받고, 메일로 간 인증번호를 꺼낸다. */
    private String sendCode(String email) throws Exception {
        assertEquals(204, post("/auth/email/send-code", json("email", email)).getResponse().getStatus());
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(mailer, times(1)).sendCode(eq(email), code.capture(), anyLong());
        return code.getValue();
    }

    private String verifyToken(String email, String code) throws Exception {
        MvcResult r = post("/auth/email/verify", json("email", email, "code", code));
        assertEquals(200, r.getResponse().getStatus());
        return JsonPath.read(r.getResponse().getContentAsString(), "$.verificationToken");
    }

    private static String wrong(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    // ---------------------------------------------------------------- 정상 흐름

    @Test
    @DisplayName("인증번호 받기 → 확인(토큰 발급) → 토큰으로 가입. 토큰은 한 번만 쓸 수 있다")
    void fullFlow_signupWithToken() throws Exception {
        String code = sendCode(EMAIL);
        assertTrue(code.matches("\\d{6}"));

        MvcResult verified = post("/auth/email/verify", json("email", EMAIL, "code", code));
        assertEquals(200, verified.getResponse().getStatus());
        String token = JsonPath.read(verified.getResponse().getContentAsString(), "$.verificationToken");
        assertEquals(1800, ((Number) JsonPath.read(verified.getResponse().getContentAsString(), "$.expiresIn")).intValue());

        assertEquals(201, post("/auth/signup", signupBody(EMAIL, "newuser", token)).getResponse().getStatus());
        assertTrue(userRepository.existsByEmail(EMAIL));
        assertNotNull(verificationRepository.findAll().get(0).getUsedAt(), "가입에 쓴 토큰은 사용 처리된다");
    }

    @Test
    @DisplayName("저장된 인증번호는 원문이 아니라 해시다")
    void codeIsStoredHashed() throws Exception {
        String code = sendCode(EMAIL);
        EmailVerification saved = verificationRepository.findAll().get(0);
        assertEquals(64, saved.getCodeHash().length());
        assertTrue(!saved.getCodeHash().contains(code));
    }

    @Test
    @DisplayName("기본 설정(필수 아님)에서는 토큰 없이도 예전처럼 가입된다 - 인증 화면이 없는 이전 앱")
    void withoutToken_stillSignsUpWhileNotRequired() throws Exception {
        assertEquals(201, post("/auth/signup", signupBody(EMAIL, "olduser", null)).getResponse().getStatus());
    }

    // ---------------------------------------------------------------- 거절

    @Test
    @DisplayName("이미 가입된 이메일이면 409(EMAIL_DUPLICATED) 이고 메일을 보내지 않는다")
    void sendCode_existingEmail_is409() throws Exception {
        post("/auth/signup", signupBody(EMAIL, "olduser", null));

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/auth/email/send-code")
                        .contentType(MediaType.APPLICATION_JSON).content(json("email", EMAIL)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("EMAIL_DUPLICATED"));
        verify(mailer, never()).sendCode(anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("이메일 형식이 틀리면 400")
    void sendCode_badEmail_is400() throws Exception {
        assertEquals(400, post("/auth/email/send-code", json("email", "bad-email")).getResponse().getStatus());
    }

    @Test
    @DisplayName("같은 이메일로 60초 안에 다시 요청하면 429")
    void sendCode_cooldown_is429() throws Exception {
        sendCode(EMAIL);
        assertEquals(429, post("/auth/email/send-code", json("email", EMAIL)).getResponse().getStatus());
    }

    @Test
    @DisplayName("같은 이메일로 하루 5번을 넘게 받으면 429")
    void sendCode_dailyLimit_is429() throws Exception {
        for (int i = 0; i < 5; i++) {
            EmailVerification old = new EmailVerification();
            old.setEmail(EMAIL);
            old.setCodeHash("0".repeat(64));
            old.setExpiresAt(LocalDateTime.now());
            old.setCreatedAt(LocalDateTime.now().minusMinutes(10 + i)); // 재발송 대기 시간은 지난 상태
            old.setUsedAt(LocalDateTime.now());
            verificationRepository.save(old);
        }
        assertEquals(429, post("/auth/email/send-code", json("email", EMAIL)).getResponse().getStatus());
        verify(mailer, never()).sendCode(anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("메일 발송에 실패하면 503 으로 알린다")
    void sendCode_mailFailure_is503() throws Exception {
        doThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "인증 메일을 보내지 못했어요."))
                .when(mailer).sendCode(anyString(), anyString(), anyLong());
        assertEquals(503, post("/auth/email/send-code", json("email", EMAIL)).getResponse().getStatus());
    }

    @Test
    @DisplayName("인증번호를 5번 틀리면 맞는 번호도 더는 통하지 않는다")
    void verify_tooManyWrong_locksCode() throws Exception {
        String code = sendCode(EMAIL);
        for (int i = 0; i < 5; i++) {
            assertEquals(400, post("/auth/email/verify", json("email", EMAIL, "code", wrong(code))).getResponse().getStatus());
        }
        assertEquals(400, post("/auth/email/verify", json("email", EMAIL, "code", code)).getResponse().getStatus());
    }

    @Test
    @DisplayName("만료된 인증번호는 400")
    void verify_expiredCode_is400() throws Exception {
        String code = sendCode(EMAIL);
        EmailVerification saved = verificationRepository.findAll().get(0);
        saved.setExpiresAt(LocalDateTime.now().minusSeconds(1));
        verificationRepository.save(saved);
        assertEquals(400, post("/auth/email/verify", json("email", EMAIL, "code", code)).getResponse().getStatus());
    }

    @Test
    @DisplayName("다른 이메일로 받은 토큰으로는 가입할 수 없다")
    void signup_tokenOfAnotherEmail_is400() throws Exception {
        String token = verifyToken(EMAIL, sendCode(EMAIL));
        assertEquals(400, post("/auth/signup", signupBody("other@pinkok.com", "other", token)).getResponse().getStatus());
    }

    @Test
    @DisplayName("만료된 토큰이나 이미 쓴 토큰으로는 가입할 수 없다")
    void signup_expiredOrUsedToken_is400() throws Exception {
        String token = verifyToken(EMAIL, sendCode(EMAIL));
        EmailVerification saved = verificationRepository.findAll().get(0);
        saved.setVerificationTokenExpiresAt(LocalDateTime.now().minusSeconds(1));
        verificationRepository.save(saved);
        assertEquals(400, post("/auth/signup", signupBody(EMAIL, "newuser", token)).getResponse().getStatus());

        saved.setVerificationTokenExpiresAt(LocalDateTime.now().plusMinutes(10));
        saved.setUsedAt(LocalDateTime.now());
        verificationRepository.save(saved);
        assertEquals(400, post("/auth/signup", signupBody(EMAIL, "newuser", token)).getResponse().getStatus());
    }

    @Test
    @DisplayName("대소문자만 다른 주소는 같은 이메일로 본다")
    void emailIsCaseInsensitive() throws Exception {
        assertEquals(204, post("/auth/email/send-code", json("email", "New@PinKok.com")).getResponse().getStatus());
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(mailer).sendCode(eq(EMAIL), code.capture(), anyLong());
        String token = verifyToken("NEW@pinkok.com", code.getValue());
        assertEquals(201, post("/auth/signup", signupBody(EMAIL, "newuser", token)).getResponse().getStatus());
    }
}
