package com.example.pinkok_backend.exception;

import org.springframework.http.HttpStatus;

/**
 * 앱이 메시지 문구가 아니라 코드로 갈라서 처리해야 하는 오류. 응답 본문에 {@code errorCode} 가 붙는다.
 * 예: 탈퇴 시 비밀번호 틀림(PASSWORD_MISMATCH), 다른 소셜 계정의 토큰(SOCIAL_ACCOUNT_MISMATCH).
 */
public class CodedException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;

    public CodedException(HttpStatus status, String errorCode, String message) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }
}
