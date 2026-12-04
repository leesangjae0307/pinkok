package com.example.pinkok_backend.exception;

/**
 * 회원가입에서 이미 쓰고 있는 이메일·아이디일 때. 409 로 응답하며, 어느 항목인지 앱이 알 수 있게
 * {@code errorCode} 와 {@code errors} 를 함께 내려준다 (메시지 문구를 뒤져서 짐작하지 않아도 되게).
 *
 * <p>{@link IllegalArgumentException} 을 상속해서, 이 예외를 모르는 쪽에서는 지금까지처럼 409 + 메시지로 보인다.
 */
public class DuplicateAccountException extends IllegalArgumentException {

    public static final String EMAIL_DUPLICATED = "EMAIL_DUPLICATED";
    public static final String USERNAME_DUPLICATED = "USERNAME_DUPLICATED";
    /** 소셜 로그인으로 처음 들어왔는데, 그 이메일의 계정이 다른 로그인 수단으로 이미 있을 때 */
    public static final String EMAIL_REGISTERED_WITH_OTHER_METHOD = "EMAIL_REGISTERED_WITH_OTHER_METHOD";

    private final String field;
    private final String errorCode;
    /** 이미 있는 계정의 로그인 수단 (소셜 로그인 충돌일 때만, 아니면 null) */
    private final String provider;

    private DuplicateAccountException(String field, String errorCode, String message) {
        this(field, errorCode, message, null);
    }

    private DuplicateAccountException(String field, String errorCode, String message, String provider) {
        super(message);
        this.field = field;
        this.errorCode = errorCode;
        this.provider = provider;
    }

    /** @param existingProvider 이미 있는 계정의 로그인 수단 (LOCAL / KAKAO / GOOGLE / NAVER, 옛 데이터의 null 은 LOCAL) */
    public static DuplicateAccountException emailRegisteredWith(String existingProvider) {
        String provider = existingProvider == null ? "LOCAL" : existingProvider;
        String how = switch (provider) {
            case "KAKAO" -> "카카오 로그인으로";
            case "GOOGLE" -> "구글 로그인으로";
            case "NAVER" -> "네이버 로그인으로";
            default -> "이메일과 비밀번호로";
        };
        return new DuplicateAccountException("email", EMAIL_REGISTERED_WITH_OTHER_METHOD,
                "이 이메일로 이미 가입된 계정이 있습니다. " + how + " 로그인해 주세요.", provider);
    }

    public static DuplicateAccountException email() {
        return new DuplicateAccountException("email", EMAIL_DUPLICATED, "이미 존재하는 이메일입니다.");
    }

    public static DuplicateAccountException username() {
        return new DuplicateAccountException("username", USERNAME_DUPLICATED, "이미 존재하는 아이디입니다.");
    }

    /** 요청 본문의 필드 이름 (email / username). */
    public String getField() {
        return field;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public String getProvider() {
        return provider;
    }
}
