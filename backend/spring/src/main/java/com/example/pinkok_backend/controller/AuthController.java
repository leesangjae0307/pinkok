package com.example.pinkok_backend.controller;

import com.example.pinkok_backend.dto.AvailabilityResponse;
import com.example.pinkok_backend.dto.EmailSendCodeRequest;
import com.example.pinkok_backend.dto.EmailVerifyRequest;
import com.example.pinkok_backend.dto.EmailVerifyResponse;
import com.example.pinkok_backend.dto.LoginRequest;
import com.example.pinkok_backend.dto.PasswordResetConfirmRequest;
import com.example.pinkok_backend.dto.PasswordResetRequest;
import com.example.pinkok_backend.dto.PasswordResetVerifyRequest;
import com.example.pinkok_backend.dto.PasswordResetVerifyResponse;
import com.example.pinkok_backend.dto.RefreshTokenRequest;
import com.example.pinkok_backend.dto.SignupRequest;
import com.example.pinkok_backend.dto.SocialLoginRequest;
import com.example.pinkok_backend.dto.TokenResponse;
import com.example.pinkok_backend.dto.UserResponse;
import com.example.pinkok_backend.security.ClientIpResolver;
import com.example.pinkok_backend.security.IpRateLimiter;
import com.example.pinkok_backend.service.AccountAvailabilityService;
import com.example.pinkok_backend.service.AuthService;
import com.example.pinkok_backend.service.EmailVerificationService;
import com.example.pinkok_backend.service.PasswordService;
import com.example.pinkok_backend.service.SocialAuthService;
import com.example.pinkok_backend.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final UserService userService;
    private final AuthService authService;
    private final SocialAuthService socialAuthService;
    private final PasswordService passwordService;
    private final AccountAvailabilityService accountAvailabilityService;
    private final IpRateLimiter ipRateLimiter;
    private final EmailVerificationService emailVerificationService;
    private final ClientIpResolver clientIpResolver;

    public AuthController(UserService userService, AuthService authService, SocialAuthService socialAuthService,
                          PasswordService passwordService, AccountAvailabilityService accountAvailabilityService,
                          IpRateLimiter ipRateLimiter, EmailVerificationService emailVerificationService,
                          ClientIpResolver clientIpResolver) {
        this.userService = userService;
        this.authService = authService;
        this.socialAuthService = socialAuthService;
        this.passwordService = passwordService;
        this.accountAvailabilityService = accountAvailabilityService;
        this.ipRateLimiter = ipRateLimiter;
        this.emailVerificationService = emailVerificationService;
        this.clientIpResolver = clientIpResolver;
    }

    /**
     * 회원가입 이메일 인증 1단계: 인증번호(6자리, 10분)를 메일로 보낸다. 로그인 없이 쓴다.
     * 형식이 틀리면 400, 이미 가입된 이메일이면 409(EMAIL_DUPLICATED), 60초 안에 다시 요청하거나
     * 하루 한도(이메일·IP 별)를 넘으면 429, 메일 발송에 실패하면 503.
     */
    @PostMapping("/email/send-code")
    public ResponseEntity<Void> sendEmailCode(@Valid @RequestBody EmailSendCodeRequest request,
                                              HttpServletRequest httpRequest) {
        String ip = clientIpResolver.resolve(httpRequest);
        ipRateLimiter.requireAllowed(ip);
        emailVerificationService.sendCode(request.getEmail(), ip);
        return ResponseEntity.noContent().build();
    }

    /**
     * 2단계: 인증번호 확인. 맞으면 30분짜리 일회용 {@code verificationToken} 을 준다. 5번 틀리면 그 인증번호는 못 쓴다.
     * 가입(POST /auth/signup)할 때 이 토큰을 함께 보낸다.
     */
    @PostMapping("/email/verify")
    public ResponseEntity<EmailVerifyResponse> verifyEmailCode(@Valid @RequestBody EmailVerifyRequest request,
                                                               HttpServletRequest httpRequest) {
        ipRateLimiter.requireAllowed(clientIpResolver.resolve(httpRequest));
        return ResponseEntity.ok(emailVerificationService.verify(request.getEmail(), request.getCode()));
    }

    /**
     * 회원가입. 이메일 인증을 마쳤으면 {@code verificationToken} 을 함께 보낸다.
     * 인증이 필수로 켜져 있는데({@code app.signup.require-email-verification=true}) 토큰이 없거나 맞지 않으면 400.
     */
    @PostMapping("/signup")
    public ResponseEntity<UserResponse> signup(@Valid @RequestBody SignupRequest request) {
        UserResponse body = UserResponse.from(userService.register(request));
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    /**
     * 가입 화면의 이메일 중복 확인. 로그인 없이 쓴다.
     * 형식이 틀리면 400, 같은 IP 에서 너무 자주 부르면 429. 최종 판단은 가입 API 가 하므로 이 결과는 안내용이다.
     */
    @GetMapping("/check-email")
    public ResponseEntity<AvailabilityResponse> checkEmail(@RequestParam(required = false) String email,
                                                           HttpServletRequest request) {
        ipRateLimiter.requireAllowedStrict(clientIpResolver.resolve(request));
        return ResponseEntity.ok(new AvailabilityResponse(accountAvailabilityService.isEmailAvailable(email)));
    }

    /** 가입 화면의 아이디(@username) 중복 확인. 규칙은 {@link #checkEmail} 과 같다. */
    @GetMapping("/check-username")
    public ResponseEntity<AvailabilityResponse> checkUsername(@RequestParam(required = false) String username,
                                                              HttpServletRequest request) {
        ipRateLimiter.requireAllowedStrict(clientIpResolver.resolve(request));
        return ResponseEntity.ok(new AvailabilityResponse(accountAvailabilityService.isUsernameAvailable(username)));
    }

    @PostMapping("/login")
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    /**
     * 소셜 로그인 (카카오·구글). 앱이 SDK 로 받은 토큰을 보내면 우리 서비스의 토큰을 돌려준다.
     * 카카오는 액세스 토큰, 구글은 ID 토큰이다. 처음이면 계정이 자동으로 만들어지고 응답의 {@code newUser} 가 true 다.
     */
    @PostMapping("/social/{provider}")
    public ResponseEntity<TokenResponse> socialLogin(@PathVariable String provider,
                                                     @Valid @RequestBody SocialLoginRequest request) {
        return ResponseEntity.ok(socialAuthService.login(provider, request.token()));
    }

    /**
     * 액세스 토큰(1시간)이 만료됐을 때 재로그인 없이 둘 다 새로 받는다.
     * 리프레시 토큰은 한 번 쓰면 그 자리에서 새 것으로 교체된다(rotation) -
     * 응답의 refreshToken으로 매번 갱신해서 다음 refresh에 써야 한다.
     */
    @PostMapping("/refresh")
    public ResponseEntity<TokenResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(authService.refresh(request.getRefreshToken()));
    }

    /** 이 리프레시 토큰만 폐기한다(다른 기기 세션엔 영향 없음). 액세스 토큰은 만료될 때까지는 그대로 유효하다. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshTokenRequest request) {
        authService.logout(request.getRefreshToken());
        return ResponseEntity.noContent().build();
    }

    /**
     * 비밀번호 재설정 1단계: 이메일로 인증번호(6자리, 10분) 발송.
     * 가입된 이메일인지 알 수 없게 항상 204 로 답한다. 같은 이메일로는 60초 안에 다시 보내지 않는다.
     */
    @PostMapping("/password-reset/request")
    public ResponseEntity<Void> requestPasswordReset(@Valid @RequestBody PasswordResetRequest request) {
        passwordService.requestReset(request.getEmail());
        return ResponseEntity.noContent().build();
    }

    /** 2단계: 인증번호 확인. 맞으면 15분짜리 일회용 {@code resetToken} 을 준다. 5번 틀리면 그 인증번호는 못 쓴다. */
    @PostMapping("/password-reset/verify")
    public ResponseEntity<PasswordResetVerifyResponse> verifyPasswordReset(
            @Valid @RequestBody PasswordResetVerifyRequest request) {
        return ResponseEntity.ok(passwordService.verify(request.getEmail(), request.getCode()));
    }

    /** 3단계: 새 비밀번호 설정. 성공하면 그 계정의 모든 로그인이 끊기니 새로 로그인해야 한다. */
    @PostMapping("/password-reset/confirm")
    public ResponseEntity<Void> confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request) {
        passwordService.confirmReset(request.getResetToken(), request.getNewPassword());
        return ResponseEntity.noContent().build();
    }
}
