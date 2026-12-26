package com.example.pinkok_backend.service;

import com.example.pinkok_backend.dto.TokenResponse;
import com.example.pinkok_backend.entity.Avatar;
import com.example.pinkok_backend.entity.SocialSignupLock;
import com.example.pinkok_backend.entity.User;
import com.example.pinkok_backend.exception.DuplicateAccountException;
import com.example.pinkok_backend.repository.AvatarRepository;
import com.example.pinkok_backend.repository.SocialSignupLockRepository;
import com.example.pinkok_backend.repository.UserRepository;
import com.example.pinkok_backend.social.GoogleSocialClient;
import com.example.pinkok_backend.social.KakaoSocialClient;
import com.example.pinkok_backend.social.NaverSocialClient;
import com.example.pinkok_backend.social.SocialAuthClient;
import com.example.pinkok_backend.social.SocialProfile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 소셜 로그인(카카오·구글·네이버). 앱이 SDK 로 받은 토큰을 제공자에게 확인한 뒤, <b>우리 서비스의 토큰</b>을 발급한다.
 * 이후에는 일반 로그인과 똑같이 accessToken / refreshToken 으로 동작한다.
 *
 * <ul>
 *   <li>처음 보는 사용자면 계정을 자동으로 만든다 (아이디·아바타는 자동, 닉네임은 제공자 이름). 응답의 {@code newUser=true}</li>
 *   <li>이메일이 같다는 이유로 기존 이메일 계정과 <b>자동으로 합치지 않는다</b> — 이메일을 가진 사람이 곧 그 계정 주인이라는 보장이 없다.</li>
 * </ul>
 */
@Service
public class SocialAuthService {

    private static final int NICKNAME_MAX = 50;
    private static final String DEFAULT_NICKNAME = "여행자";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final Map<String, SocialAuthClient> clients;
    private final UserRepository userRepository;
    private final AvatarRepository avatarRepository;
    private final AuthService authService;
    private final SocialSignupLockRepository signupLockRepository;
    private final TransactionTemplate transaction;
    private final TransactionTemplate newTransaction;

    public SocialAuthService(KakaoSocialClient kakao,
                             GoogleSocialClient google,
                             NaverSocialClient naver,
                             UserRepository userRepository,
                             AvatarRepository avatarRepository,
                             AuthService authService,
                             SocialSignupLockRepository signupLockRepository,
                             PlatformTransactionManager transactionManager) {
        this.clients = Map.of("KAKAO", kakao, "GOOGLE", google, "NAVER", naver);
        this.userRepository = userRepository;
        this.avatarRepository = avatarRepository;
        this.authService = authService;
        this.signupLockRepository = signupLockRepository;
        this.transaction = new TransactionTemplate(transactionManager);
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * 소셜 토큰의 주인을 확인만 한다 (로그인·가입은 하지 않음). 회원 탈퇴 직전 본인 확인에 쓴다.
     * 토큰이 유효하지 않으면 각 제공자 클라이언트가 던지는 오류가 그대로 올라간다.
     */
    public SocialProfile verify(String provider, String token) {
        SocialAuthClient client = clients.get(provider.toUpperCase(Locale.ROOT));
        if (client == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "지원하지 않는 소셜 로그인입니다: " + provider);
        }
        return client.verify(token);
    }

    /**
     * 트랜잭션을 직접 나눈다. 제공자 확인(외부 호출)은 DB 연결을 잡지 않은 채 하고,
     * 가입은 소셜 계정별 잠금을 잡은 뒤 "이미 있는지"를 한 번 더 확인한다. 로그인 요청이 동시에 여러 번 와도
     * (느릴 때 버튼을 다시 누른 경우, 서버 인스턴스가 여러 개인 경우) 회원은 하나만 만들어진다.
     */
    public TokenResponse login(String providerName, String token) {
        String provider = providerName.toUpperCase(Locale.ROOT);
        SocialAuthClient client = clients.get(provider);
        if (client == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "지원하지 않는 소셜 로그인입니다: " + providerName + " (kakao, google, naver)");
        }

        SocialProfile profile = client.verify(token);

        TokenResponse existing = transaction.execute(status -> loginExisting(provider, profile.uid()));
        if (existing != null) {
            return existing;
        }

        String lockKey = lockKey(provider, profile.uid());
        ensureLockRow(lockKey);
        return transaction.execute(status -> {
            signupLockRepository.lock(lockKey);
            // 잠금을 기다리는 동안 먼저 온 요청이 가입을 끝냈을 수 있다
            TokenResponse created = loginExisting(provider, profile.uid());
            return created != null ? created : authService.issueTokens(createUser(provider, profile), true);
        });
    }

    /** 가입한 적이 없으면 null. */
    private TokenResponse loginExisting(String provider, String uid) {
        User user = userRepository.findByProviderAndProviderUid(provider, uid).orElse(null);
        if (user == null) {
            return null;
        }
        if (user.getDeletedAt() != null) {
            throw new BadCredentialsException("탈퇴한 계정입니다.");
        }
        return authService.issueTokens(user, false);
    }

    /** 잠글 행을 먼저 만들어 둔다 (따로 커밋해야 다른 요청이 같은 행을 보고 기다린다). */
    private void ensureLockRow(String lockKey) {
        try {
            newTransaction.executeWithoutResult(status -> {
                if (!signupLockRepository.existsById(lockKey)) {
                    signupLockRepository.saveAndFlush(new SocialSignupLock(lockKey));
                }
            });
        } catch (DataIntegrityViolationException alreadyCreated) {
            // 같은 순간에 온 다른 요청이 만들었다
        }
    }

    /** 탈퇴 뒤에도 남는 값이라 소셜 ID 원문 대신 해시를 쓴다. */
    private static String lockKey(String provider, String uid) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((provider + ":" + uid).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private User createUser(String provider, SocialProfile profile) {
        String email = null;
        if (StringUtils.hasText(profile.email()) && profile.emailVerified()) {
            // 이미 있는 계정이 어떤 수단으로 만든 것인지 알려 준다 (카카오로 만든 계정에 "비밀번호로 로그인" 이라고 하면 안 된다)
            userRepository.findByEmail(profile.email()).ifPresent(existing -> {
                throw DuplicateAccountException.emailRegisteredWith(existing.getProvider());
            });
            email = profile.email();
        }

        LocalDateTime now = LocalDateTime.now();
        User user = new User();
        user.setEmail(email);
        user.setProvider(provider);
        user.setProviderUid(profile.uid());
        user.setUsername(newUsername(provider));
        user.setNickname(nicknameOf(profile));
        user.setAvatar(randomAvatar());
        user.setCreatedAt(now);
        user.setUpdatedAt(now);
        return userRepository.save(user);
    }

    /** 영문 소문자·숫자·밑줄만 (일반 가입의 @아이디 규칙과 같게). 예: kakao_3fa9c01b */
    private String newUsername(String provider) {
        for (int i = 0; i < 10; i++) {
            String candidate = provider.toLowerCase(Locale.ROOT) + "_" + String.format("%08x", RANDOM.nextInt());
            if (!userRepository.existsByUsername(candidate)) {
                return candidate;
            }
        }
        throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "계정 아이디를 만들지 못했습니다. 다시 시도해 주세요.");
    }

    private String nicknameOf(SocialProfile profile) {
        if (!StringUtils.hasText(profile.nickname())) {
            return DEFAULT_NICKNAME;
        }
        String nickname = profile.nickname().trim();
        return nickname.length() <= NICKNAME_MAX ? nickname : nickname.substring(0, NICKNAME_MAX);
    }

    private Avatar randomAvatar() {
        List<Avatar> avatars = avatarRepository.findAllByOrderByDisplayOrderAsc();
        return avatars.isEmpty() ? null : avatars.get(RANDOM.nextInt(avatars.size()));
    }
}
