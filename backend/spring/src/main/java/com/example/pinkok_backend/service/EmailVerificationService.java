package com.example.pinkok_backend.service;

import com.example.pinkok_backend.dto.EmailVerifyResponse;
import com.example.pinkok_backend.entity.EmailVerification;
import com.example.pinkok_backend.exception.DuplicateAccountException;
import com.example.pinkok_backend.repository.EmailVerificationRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

/**
 * 회원가입 이메일 인증. 실제로 받을 수 있는 이메일인지 확인한 뒤에만 가입되게 한다.
 *
 * <p>흐름: 인증번호 발송(6자리, 10분) → 인증번호 확인(인증 완료 토큰 30분 발급) → 가입할 때 토큰을 함께 보냄.
 * 비밀번호 재설정({@link PasswordService})과 같은 방식이다.
 *
 * <p>메일 폭탄에 쓰이지 않도록 같은 이메일로는 60초에 한 번, 하루에 이메일·IP 별 정해진 횟수까지만 보낸다.
 * 잘못된 입력은 401 이 아니라 400 으로 답한다 (앱의 axios 인터셉터가 401 을 토큰 만료로 보기 때문).
 */
@Service
public class EmailVerificationService {

    static final long CODE_VALID_MINUTES = 10;
    static final long TOKEN_VALID_MINUTES = 30;
    static final long RESEND_COOLDOWN_SECONDS = 60;
    static final int MAX_ATTEMPTS = 5;

    private static final String BAD_CODE = "인증번호가 올바르지 않거나 만료되었습니다.";
    static final String BAD_TOKEN = "이메일 인증이 만료되었거나 올바르지 않습니다. 인증번호를 다시 받아 주세요.";
    static final String NOT_VERIFIED = "이메일 인증을 먼저 해 주세요.";

    private final EmailVerificationRepository repository;
    private final AccountAvailabilityService accountAvailabilityService;
    private final SignupCodeMailer mailer;
    private final int dailyLimitPerEmail;
    private final int dailyLimitPerIp;
    private final boolean required;
    private final SecureRandom secureRandom = new SecureRandom();

    public EmailVerificationService(EmailVerificationRepository repository,
                                    AccountAvailabilityService accountAvailabilityService,
                                    SignupCodeMailer mailer,
                                    @Value("${app.email-verification.daily-limit-per-email:5}") int dailyLimitPerEmail,
                                    @Value("${app.email-verification.daily-limit-per-ip:20}") int dailyLimitPerIp,
                                    @Value("${app.signup.require-email-verification:false}") boolean required) {
        this.repository = repository;
        this.accountAvailabilityService = accountAvailabilityService;
        this.mailer = mailer;
        this.dailyLimitPerEmail = dailyLimitPerEmail;
        this.dailyLimitPerIp = dailyLimitPerIp;
        this.required = required;
    }

    /**
     * 인증번호를 보낸다.
     *
     * <p>형식이 틀리면 400, 이미 가입된 이메일이면 409(EMAIL_DUPLICATED), 너무 자주 요청하면 429.
     * 메일 발송에 실패하면 503 이고, 이때 저장한 인증번호는 롤백된다.
     */
    @Transactional
    public void sendCode(String rawEmail, String requestIp) {
        String email = normalize(rawEmail);
        if (!accountAvailabilityService.isEmailAvailable(email)) {
            throw DuplicateAccountException.email();
        }

        LocalDateTime now = LocalDateTime.now();
        Optional<EmailVerification> latest = repository.findFirstByEmailOrderByIdDesc(email);
        if (latest.isPresent()) {
            long waited = Duration.between(latest.get().getCreatedAt(), now).toSeconds();
            if (waited < RESEND_COOLDOWN_SECONDS) {
                throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                        (RESEND_COOLDOWN_SECONDS - waited) + "초 후에 다시 받을 수 있어요.");
            }
        }
        LocalDateTime dayAgo = now.minusDays(1);
        if (repository.countByEmailAndCreatedAtAfter(email, dayAgo) >= dailyLimitPerEmail
                || (requestIp != null && repository.countByRequestIpAndCreatedAtAfter(requestIp, dayAgo) >= dailyLimitPerIp)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "오늘 받을 수 있는 인증번호 횟수를 넘었어요. 내일 다시 시도해 주세요.");
        }

        // 이전에 보낸 인증번호는 모두 무효로 한다
        repository.findAllByEmailAndUsedAtIsNull(email).forEach(v -> v.setUsedAt(now));

        String code = String.format("%06d", secureRandom.nextInt(1_000_000));
        EmailVerification entity = new EmailVerification();
        entity.setEmail(email);
        entity.setCodeHash(hashCode(email, code));
        entity.setExpiresAt(now.plusMinutes(CODE_VALID_MINUTES));
        entity.setRequestIp(requestIp);
        entity.setCreatedAt(now);
        repository.save(entity);

        mailer.sendCode(email, code, CODE_VALID_MINUTES);
    }

    /**
     * 인증번호를 확인하고 인증 완료 토큰을 준다. 틀린 횟수는 롤백되지 않고 남아야 하므로
     * {@code noRollbackFor} 를 건다.
     */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public EmailVerifyResponse verify(String rawEmail, String code) {
        String email = normalize(rawEmail);
        LocalDateTime now = LocalDateTime.now();

        EmailVerification entry = repository.findFirstByEmailAndUsedAtIsNullOrderByIdDesc(email)
                .filter(v -> v.getExpiresAt().isAfter(now) && v.getAttempts() < MAX_ATTEMPTS)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, BAD_CODE));

        if (!constantTimeEquals(entry.getCodeHash(), hashCode(email, code))) {
            entry.setAttempts(entry.getAttempts() + 1);
            repository.save(entry);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, BAD_CODE);
        }

        String token = randomToken();
        entry.setVerificationTokenHash(sha256Hex(token));
        entry.setVerificationTokenExpiresAt(now.plusMinutes(TOKEN_VALID_MINUTES));
        repository.save(entry);
        return new EmailVerifyResponse(token, Duration.ofMinutes(TOKEN_VALID_MINUTES).toSeconds());
    }

    /**
     * 가입할 때 부른다. 토큰이 그 이메일로 발급된 것이면 사용 처리한다 (한 번만 쓸 수 있다).
     * 가입 트랜잭션 안에서 불리므로, 가입이 실패하면 사용 처리도 함께 되돌려진다.
     *
     * <p>토큰 없이 오면: 인증이 필수({@code app.signup.require-email-verification=true})면 400,
     * 아니면 예전처럼 그냥 통과한다 (인증 화면이 없는 이전 버전 앱도 가입할 수 있게).
     */
    @Transactional
    public void consumeForSignup(String rawEmail, String token) {
        if (token == null || token.isBlank()) {
            if (required) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, NOT_VERIFIED);
            }
            return;
        }
        String email = normalize(rawEmail);
        LocalDateTime now = LocalDateTime.now();
        EmailVerification entry = repository.findByVerificationTokenHashAndUsedAtIsNull(sha256Hex(token.strip()))
                .filter(v -> v.getEmail().equals(email))
                .filter(v -> v.getVerificationTokenExpiresAt() != null && v.getVerificationTokenExpiresAt().isAfter(now))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, BAD_TOKEN));
        entry.setUsedAt(now);
        repository.save(entry);
    }

    /** 대소문자만 다른 주소는 같은 사람으로 본다 (users.email 비교도 대소문자를 가리지 않는다). */
    private static String normalize(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    /** 6자리는 경우의 수가 적으니 이메일을 섞어 해시한다. 시도 횟수 제한이 실제 방어선이다. */
    private static String hashCode(String email, String code) {
        return sha256Hex(email + ":" + code);
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static boolean constantTimeEquals(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", e);
        }
    }
}
