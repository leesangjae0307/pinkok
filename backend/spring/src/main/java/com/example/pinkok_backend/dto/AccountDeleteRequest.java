package com.example.pinkok_backend.dto;

import lombok.Getter;
import lombok.Setter;

/**
 * 회원 탈퇴. 되돌릴 수 없는 동작이라 본인 확인을 한 번 더 받는다
 * (폰을 잠깐 빌려준 사이에 눌리는 것 같은 사고를 막기 위해).
 *
 * <p>어느 값이 필요한지는 서버가 계정의 가입 수단(provider)으로 정한다 — 앱이 보낸 값으로 정하지 않는다.
 * <ul>
 *   <li>이메일 가입(LOCAL): {@code password}</li>
 *   <li>소셜 가입(KAKAO/GOOGLE/NAVER): 탈퇴 직전 그 소셜 로그인을 다시 거쳐 받은 {@code token}
 *       (POST /auth/social/{provider} 에 보내는 것과 같은 토큰)</li>
 * </ul>
 */
@Getter
@Setter
public class AccountDeleteRequest {

    /** 이메일 가입 계정의 비밀번호 */
    private String password;

    /** 소셜 가입 계정의 소셜 토큰 (카카오 액세스 토큰, 구글 ID 토큰, 네이버 액세스 토큰) */
    private String token;
}
