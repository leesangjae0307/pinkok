package com.example.pinkok_backend.auth;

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
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static com.example.pinkok_backend.auth.EmailVerificationTest.EMAIL;
import static com.example.pinkok_backend.auth.EmailVerificationTest.json;
import static com.example.pinkok_backend.auth.EmailVerificationTest.signupBody;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** 인증을 필수로 켠 경우 ({@code app.signup.require-email-verification=true}). */
@SpringBootTest(properties = "app.signup.require-email-verification=true")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class EmailVerificationRequiredTest {

    @Autowired MockMvc mockMvc;
    @Autowired UserRepository userRepository;
    @Autowired EmailVerificationRepository verificationRepository;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;

    @MockitoBean SignupCodeMailer mailer;

    @BeforeEach
    void setUp() {
        verificationRepository.deleteAll();
        userRepository.deleteAll();
    }

    private MvcResult call(String url, String content) throws Exception {
        return mockMvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(content)).andReturn();
    }

    @Test
    @DisplayName("필수로 켜면 토큰 없이는 가입할 수 없다 (400)")
    void withoutToken_is400() throws Exception {
        assertEquals(400, call("/auth/signup", signupBody(EMAIL, "newuser", null)).getResponse().getStatus());
        assertEquals(false, userRepository.existsByEmail(EMAIL));
    }

    @Test
    @DisplayName("필수로 켜도 인증을 마친 토큰이 있으면 가입된다")
    void withToken_signsUp() throws Exception {
        assertEquals(204, call("/auth/email/send-code", json("email", EMAIL)).getResponse().getStatus());
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(mailer).sendCode(eq(EMAIL), code.capture(), anyLong());

        MvcResult verified = call("/auth/email/verify", json("email", EMAIL, "code", code.getValue()));
        String token = JsonPath.read(verified.getResponse().getContentAsString(), "$.verificationToken");

        assertEquals(201, call("/auth/signup", signupBody(EMAIL, "newuser", token)).getResponse().getStatus());
    }

    @Test
    @DisplayName("필수로 켜도 로그인은 그대로 된다 (기존 회원은 인증을 다시 하지 않는다)")
    void login_isNotAffected() throws Exception {
        // 인증 기능 전에 가입한 회원처럼, 토큰 없이 DB 에 바로 넣은 계정
        com.example.pinkok_backend.entity.User user = new com.example.pinkok_backend.entity.User();
        user.setEmail("old@pinkok.com");
        user.setUsername("olduser");
        user.setNickname("기존회원");
        user.setPasswordHash(passwordEncoder.encode("pass1234"));
        user.setProvider("LOCAL");
        user.setCreatedAt(java.time.LocalDateTime.now());
        user.setUpdatedAt(java.time.LocalDateTime.now());
        userRepository.save(user);

        assertEquals(200, call("/auth/login", json("email", "old@pinkok.com", "password", "pass1234"))
                .getResponse().getStatus());
    }
}
