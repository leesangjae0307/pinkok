package com.example.pinkok_backend.dto;

import com.example.pinkok_backend.entity.User;
import lombok.Getter;

@Getter
public class UserResponse {

    private final Long id;
    private final String email;
    private final String username;
    private final String nickname;
    private final String profileImageUrl;
    private final AvatarResponse avatar;
    /** 로그인 수단: LOCAL(이메일·비밀번호) / KAKAO / GOOGLE / NAVER. 소셜 계정은 비밀번호가 없어서 변경 메뉴를 숨길 때 쓴다 */
    private final String provider;

    private UserResponse(User user) {
        this.id = user.getId();
        this.email = user.getEmail();
        this.username = user.getUsername();
        this.nickname = user.getNickname();
        this.profileImageUrl = user.getProfileImageUrl();
        this.avatar = user.getAvatar() == null ? null : AvatarResponse.from(user.getAvatar());
        this.provider = user.getProvider() == null ? "LOCAL" : user.getProvider();
    }

    public static UserResponse from(User user) {
        return new UserResponse(user);
    }
}
