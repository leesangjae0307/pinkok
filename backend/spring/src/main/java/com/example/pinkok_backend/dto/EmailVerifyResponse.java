package com.example.pinkok_backend.dto;

/** 인증번호가 맞으면 받는 일회용 토큰. 회원가입할 때 {@code verificationToken} 으로 함께 보낸다. expiresIn 은 초. */
public record EmailVerifyResponse(String verificationToken, long expiresIn) {
}
