package com.example.pinkok_backend.service;

import com.example.pinkok_backend.dto.SignupRequest;
import com.example.pinkok_backend.entity.Avatar;
import com.example.pinkok_backend.entity.User;
import com.example.pinkok_backend.exception.CodedException;
import com.example.pinkok_backend.exception.DuplicateAccountException;
import com.example.pinkok_backend.social.SocialProfile;
import com.example.pinkok_backend.repository.UserRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;

@Service
public class UserService {

    private static final String WITHDRAWN_NICKNAME = "탈퇴한 사용자";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AvatarService avatarService;
    private final FileService fileService;
    private final TripService tripService;
    private final RefreshTokenService refreshTokenService;
    private final PushTokenService pushTokenService;
    private final EmailVerificationService emailVerificationService;
    private final SocialAuthService socialAuthService;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       AvatarService avatarService, FileService fileService,
                       TripService tripService, RefreshTokenService refreshTokenService,
                       PushTokenService pushTokenService, EmailVerificationService emailVerificationService,
                       SocialAuthService socialAuthService) {
        this.pushTokenService = pushTokenService;
        this.emailVerificationService = emailVerificationService;
        this.socialAuthService = socialAuthService;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.avatarService = avatarService;
        this.fileService = fileService;
        this.tripService = tripService;
        this.refreshTokenService = refreshTokenService;
    }

    @Transactional
    public User register(SignupRequest request) {

        if (userRepository.existsByEmail(request.getEmail())) {
            throw DuplicateAccountException.email();
        }
        if (userRepository.existsByUsername(request.getUsername())) {
            throw DuplicateAccountException.username();
        }
        // 중복 확인 뒤에 써야, 중복으로 실패한 가입이 인증 토큰을 써 버리지 않는다
        emailVerificationService.consumeForSignup(request.getEmail(), request.getVerificationToken());

        LocalDateTime now = LocalDateTime.now();

        User user = new User();
        user.setEmail(request.getEmail());
        user.setPasswordHash(passwordEncoder.encode(request.getPassword()));
        user.setUsername(request.getUsername());
        user.setNickname(request.getNickname());
        user.setProvider("LOCAL");
        user.setCreatedAt(now);
        user.setUpdatedAt(now);

        if (request.getAvatarId() != null) {
            Avatar avatar = avatarService.getEntityOrThrow(request.getAvatarId());
            user.setAvatar(avatar);
        }

        try {
            // 바로 반영(flush)해서, 위의 확인과 저장 사이에 같은 이메일·아이디로 먼저 가입한 사람이 있으면 여기서 알아챈다
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            DuplicateAccountException duplicate = classifyDuplicate(
                    e.getMostSpecificCause().getMessage(), request.getEmail(), request.getUsername());
            if (duplicate == null) {
                throw e;
            }
            throw duplicate;
        }
    }

    /**
     * 저장 중 유니크 제약에 걸린 오류 메시지에서 이메일 쪽인지 아이디 쪽인지 가린다.
     * MySQL 은 "Duplicate entry '값' for key ..." 처럼 중복된 값을 메시지에 담아 주므로, 그 값이 이메일인지 아이디인지로 본다.
     *
     * @return 이메일·아이디 중복이면 해당 예외, 중복 오류가 아니거나 가릴 수 없으면 null
     */
    static DuplicateAccountException classifyDuplicate(String causeMessage, String email, String username) {
        if (causeMessage == null) {
            return null;
        }
        String message = causeMessage.toLowerCase(Locale.ROOT);
        if (!message.contains("duplicate") && !message.contains("unique")) {
            return null;
        }
        if (email != null && message.contains(email.toLowerCase(Locale.ROOT))) {
            return DuplicateAccountException.email();
        }
        if (username != null && message.contains(username.toLowerCase(Locale.ROOT))) {
            return DuplicateAccountException.username();
        }
        return null;
    }

    /**
     * 프로필에서 아바타를 고르거나 바꿀 때.
     * 아바타와 프로필 사진은 둘 중 하나만 쓰므로, 올려둔 프로필 사진은 지운다.
     */
    @Transactional
    public User selectAvatar(Long userId, Long avatarId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalStateException("사용자를 찾을 수 없습니다."));
        user.setAvatar(avatarService.getEntityOrThrow(avatarId));

        String oldImageUrl = user.getProfileImageUrl();
        user.setProfileImageUrl(null);
        fileService.deleteAfterCommit(oldImageUrl);

        user.setUpdatedAt(LocalDateTime.now());
        return userRepository.save(user);
    }

    /**
     * 아이디(@username) 변경. 소셜 로그인으로 가입하면 아이디가 자동으로 만들어져서, 직접 바꿀 수 있게 한다.
     *
     * <p>지금 아이디와 같으면 아무것도 바꾸지 않고 그대로 돌려준다. 다른 사람이 쓰는 아이디(탈퇴한 사람이 남긴 아이디 포함)면
     * 409(USERNAME_DUPLICATED). 초대·팀원·기록은 아이디가 아니라 사용자 ID 로 이어져 있어서, 바꿔도 끊기지 않는다.
     * 변경 횟수·주기는 제한하지 않는다.
     */
    @Transactional
    public User updateUsername(Long userId, String username) {
        User user = getUserOrThrow(userId);
        if (username.equals(user.getUsername())) {
            return user;
        }
        if (userRepository.existsByUsername(username)) {
            throw DuplicateAccountException.username();
        }
        user.setUsername(username);
        user.setUpdatedAt(LocalDateTime.now());
        try {
            // 바로 반영해서, 확인과 저장 사이에 같은 아이디를 먼저 가져간 사람이 있으면 여기서 알아챈다
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw DuplicateAccountException.username();
        }
    }

    /** 닉네임 변경. */
    @Transactional
    public User updateNickname(Long userId, String nickname) {
        User user = getUserOrThrow(userId);
        user.setNickname(nickname.strip());
        user.setUpdatedAt(LocalDateTime.now());
        return userRepository.save(user);
    }

    /**
     * 프로필 사진 변경. POST /files 로 먼저 올리고 받은 주소를 넘긴다.
     * 아바타와 프로필 사진은 둘 중 하나만 쓰므로, 고른 아바타는 해제한다.
     */
    @Transactional
    public User updateProfileImage(Long userId, String profileImageUrl) {
        fileService.validateImageUrl(profileImageUrl);

        User user = getUserOrThrow(userId);
        String oldImageUrl = user.getProfileImageUrl();

        user.setProfileImageUrl(profileImageUrl);
        user.setAvatar(null);
        user.setUpdatedAt(LocalDateTime.now());

        // 같은 사진을 다시 고른 경우엔 지우면 안 된다
        if (!Objects.equals(oldImageUrl, profileImageUrl)) {
            fileService.deleteAfterCommit(oldImageUrl);
        }
        return userRepository.save(user);
    }

    /**
     * 회원 탈퇴. 행을 지우지 않고 <b>지웠다고 표시</b>하고 개인정보만 없앤다(소프트 삭제).
     *
     * <p>여행을 여럿이 함께 쓰기 때문이다. 정훈이 탈퇴했다고 그가 남긴 기록과 영상을 지워버리면
     * 같이 간 사람의 여행 화면과 PinLog 영상이 깨진다. 그래서 기록은 남기고,
     * 이메일·닉네임·프로필 사진 같은 <b>개인을 알아볼 수 있는 정보만</b> 지운다.
     *
     * <p>내가 주인이던 여행은 <b>닉네임 가나다 순 첫 번째 팀원에게 자동으로 넘어간다.</b>
     * 떠나는 사람에게 "주인을 직접 넘기고 오라"고 요구하면 번거롭고, 주인 없는 여행을 남기면
     * 아무도 그 여행을 수정·삭제할 수 없게 되기 때문이다. 혼자 쓰던 여행은 넘길 사람이 없어
     * 함께 삭제된다. (직접 고르고 싶으면 PATCH /trips/{id}/owner 로 미리 넘기면 된다)
     */
    @Transactional
    public void delete(Long userId, String password, String socialToken) {
        User user = getUserOrThrow(userId);
        confirmIdentity(user, password, socialToken);

        // 내가 주인이던 여행은 남은 팀원에게 넘기고, 혼자 쓰던 여행은 같이 지운다
        tripService.cleanupOwnedTripsFor(userId);

        String oldProfileImageUrl = user.getProfileImageUrl();

        user.setDeletedAt(LocalDateTime.now());
        user.setUpdatedAt(LocalDateTime.now());
        // 같은 이메일로 다시 가입할 수 있도록 비운다 (이메일에 UNIQUE 제약이 있다)
        user.setEmail(null);
        user.setPasswordHash(null);
        user.setNickname(WITHDRAWN_NICKNAME);
        user.setProfileImageUrl(null);
        user.setAvatar(null);
        user.setProviderUid(null);
        userRepository.save(user);

        // 아이디(username)는 남긴다. 팀원 목록이나 기록 작성자를 추적할 수 있어야 하고,
        // 지워버리면 남이 같은 아이디로 가입해 "그 사람인 척" 할 수 있다.

        refreshTokenService.revokeAllForUser(userId);
        // 탈퇴한 사람의 폰으로 알림이 더 가지 않도록 기기 토큰도 지운다
        pushTokenService.removeAllOf(userId);
        fileService.deleteAfterCommit(oldProfileImageUrl);
    }

    /**
     * 탈퇴 전 본인 확인. 무엇을 받을지는 계정의 가입 수단으로 서버가 정한다.
     * 실패는 전부 400 이다 — 401 이면 앱이 "로그인 만료" 로 보고 토큰을 갱신하려 한다.
     */
    private void confirmIdentity(User user, String password, String socialToken) {
        String provider = user.getProvider() == null ? "LOCAL" : user.getProvider();
        if ("LOCAL".equals(provider)) {
            if (password == null || password.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "비밀번호를 입력해 주세요.");
            }
            if (user.getPasswordHash() == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
                throw new CodedException(HttpStatus.BAD_REQUEST, "PASSWORD_MISMATCH", "비밀번호가 올바르지 않습니다.");
            }
            return;
        }

        if (socialToken == null || socialToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "소셜 로그인으로 가입한 계정입니다. 로그인을 한 번 더 거쳐 받은 token 을 보내 주세요.");
        }
        SocialProfile profile;
        try {
            profile = socialAuthService.verify(provider, socialToken.strip());
        } catch (ResponseStatusException e) {
            if (e.getStatusCode().value() == HttpStatus.UNAUTHORIZED.value()) {
                throw new CodedException(HttpStatus.BAD_REQUEST, "SOCIAL_TOKEN_INVALID",
                        "소셜 로그인 확인에 실패했습니다. 다시 로그인해 주세요.");
            }
            throw e; // 키 미설정(503)·제공자 장애(502)는 그대로
        }
        if (user.getProviderUid() == null || !user.getProviderUid().equals(profile.uid())) {
            throw new CodedException(HttpStatus.BAD_REQUEST, "SOCIAL_ACCOUNT_MISMATCH",
                    "지금 로그인한 계정과 다른 소셜 계정입니다. 이 계정으로 가입한 소셜 계정으로 확인해 주세요.");
        }
    }

    private User getUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다."));
    }

}
