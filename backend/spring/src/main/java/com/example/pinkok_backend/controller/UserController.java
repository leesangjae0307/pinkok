package com.example.pinkok_backend.controller;

import com.example.pinkok_backend.dto.AccountDeleteRequest;
import com.example.pinkok_backend.dto.AvatarSelectionRequest;
import com.example.pinkok_backend.dto.NicknameUpdateRequest;
import com.example.pinkok_backend.dto.PasswordChangeRequest;
import com.example.pinkok_backend.dto.ProfileImageUpdateRequest;
import com.example.pinkok_backend.dto.TokenResponse;
import com.example.pinkok_backend.dto.UserResponse;
import com.example.pinkok_backend.dto.UsernameUpdateRequest;
import com.example.pinkok_backend.dto.UserSearchResponse;
import com.example.pinkok_backend.entity.User;
import com.example.pinkok_backend.repository.UserRepository;
import com.example.pinkok_backend.security.CurrentUserId;
import com.example.pinkok_backend.service.PasswordService;
import com.example.pinkok_backend.service.TripInvitationService;
import com.example.pinkok_backend.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.springframework.http.HttpStatus.NOT_FOUND;

@RestController
@RequestMapping("/users")
public class UserController {

    private final UserRepository userRepository;
    private final UserService userService;
    private final TripInvitationService tripInvitationService;
    private final PasswordService passwordService;

    public UserController(UserRepository userRepository, UserService userService,
                          TripInvitationService tripInvitationService, PasswordService passwordService) {
        this.userRepository = userRepository;
        this.userService = userService;
        this.tripInvitationService = tripInvitationService;
        this.passwordService = passwordService;
    }

    /**
     * 회원 탈퇴. 되돌릴 수 없어서 본인 확인을 한 번 더 받는다 — 이메일 가입은 {@code password},
     * 소셜 가입은 소셜 로그인을 다시 거쳐 받은 {@code token}. 가입 수단은 서버가 판단한다.
     * 값이 없으면 400, 비밀번호가 틀리면 400(PASSWORD_MISMATCH), 다른 사람의 소셜 토큰이면 400(SOCIAL_ACCOUNT_MISMATCH),
     * 소셜 토큰이 유효하지 않으면 400(SOCIAL_TOKEN_INVALID). 401 을 쓰지 않는 이유는 앱이 401 을 로그인 만료로 보기 때문이다.
     *
     * <p>계정과 개인정보는 지우지만 남긴 기록·영상은 남는다 — 여행을 함께 쓴 팀원의 화면과
     * PinLog 가 깨지지 않게 하기 위해서다. 내가 만든 여행이 남아 있으면 409 로 막는다.
     */
    @DeleteMapping("/me")
    public ResponseEntity<Void> delete(@CurrentUserId Long userId,
                                       @Valid @RequestBody AccountDeleteRequest request) {
        userService.delete(userId, request.getPassword(), request.getToken());
        return ResponseEntity.noContent().build();
    }

    /**
     * 팀원으로 초대할 사람 찾기. 아이디(@username)와 닉네임 둘 다로 검색된다 (2글자 이상).
     *
     * <p>닉네임은 중복될 수 있어서 화면에는 아이디를 같이 보여줘야 한다. 초대할 때 서버로
     * 보내는 값도 아이디다. {@code tripId} 를 같이 주면 이미 팀원이거나 초대 중인 사람을 표시해준다.
     */
    @GetMapping("/search")
    public List<UserSearchResponse> search(@CurrentUserId Long userId,
                                           @RequestParam String keyword,
                                           @RequestParam(required = false) Long tripId) {
        return tripInvitationService.search(userId, keyword, tripId);
    }

    /**
     * 현재 로그인한 사용자 정보. Authorization: Bearer &lt;accessToken&gt; 필요.
     * 다른 컨트롤러에서 "지금 로그인한 사람"이 필요하면 이 예시처럼
     * {@link CurrentUserId} 를 파라미터에 붙이면 된다.
     */
    @GetMapping("/me")
    public ResponseEntity<UserResponse> me(@CurrentUserId Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "사용자를 찾을 수 없습니다."));
        return ResponseEntity.ok(UserResponse.from(user));
    }

    /** 닉네임 변경. */
    @PatchMapping("/me")
    public ResponseEntity<UserResponse> updateNickname(
            @CurrentUserId Long userId,
            @Valid @RequestBody NicknameUpdateRequest request) {
        User user = userService.updateNickname(userId, request.getNickname());
        return ResponseEntity.ok(UserResponse.from(user));
    }

    /**
     * 아이디(@username) 변경. 형식은 가입과 같다(영문 소문자·숫자·밑줄, 3~30자) — 틀리면 400.
     * 이미 쓰는 아이디면 409 + errorCode {@code USERNAME_DUPLICATED}. 지금 아이디와 같으면 바꾸지 않고 200.
     * 미리 확인하려면 {@code GET /auth/check-username} 을 쓴다 (자기 아이디를 넣으면 available=false).
     */
    @PatchMapping("/me/username")
    public ResponseEntity<UserResponse> updateUsername(
            @CurrentUserId Long userId,
            @Valid @RequestBody UsernameUpdateRequest request) {
        User user = userService.updateUsername(userId, request.getUsername());
        return ResponseEntity.ok(UserResponse.from(user));
    }

    /**
     * 프로필 사진 변경. {@code POST /files} 로 사진을 올리고 받은 url 을 보낸다.
     * 아바타와 프로필 사진은 둘 중 하나만 쓰므로 아바타는 해제된다.
     */
    @PatchMapping("/me/profile-image")
    public ResponseEntity<UserResponse> updateProfileImage(
            @CurrentUserId Long userId,
            @Valid @RequestBody ProfileImageUpdateRequest request) {
        User user = userService.updateProfileImage(userId, request.getProfileImageUrl());
        return ResponseEntity.ok(UserResponse.from(user));
    }

    /**
     * 아바타 선택 · 변경. 회원가입 때 고르지 않았거나 나중에 바꾸고 싶을 때 사용.
     * 목록은 {@code GET /avatars} 로 조회.
     * 아바타와 프로필 사진은 둘 중 하나만 쓰므로 올려둔 프로필 사진은 지워진다.
     */
    @PatchMapping("/me/avatar")
    public ResponseEntity<UserResponse> selectAvatar(
            @CurrentUserId Long userId,
            @Valid @RequestBody AvatarSelectionRequest request) {
        User user = userService.selectAvatar(userId, request.getAvatarId());
        return ResponseEntity.ok(UserResponse.from(user));
    }

    /**
     * 비밀번호 변경(로그인한 상태). 현재 비밀번호를 확인한다.
     *
     * <p>다른 기기의 로그인은 모두 끊기고, 응답으로 받은 새 토큰({@code accessToken}, {@code refreshToken})으로
     * 바꿔 저장해야 지금 기기가 로그아웃되지 않는다. 틀린 입력은 401 이 아니라 400 이다.
     */
    @PatchMapping("/me/password")
    public ResponseEntity<TokenResponse> changePassword(
            @CurrentUserId Long userId,
            @Valid @RequestBody PasswordChangeRequest request) {
        return ResponseEntity.ok(passwordService.change(userId, request.getCurrentPassword(), request.getNewPassword()));
    }
}
