package com.example.pinkok_backend.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException e) {
        Map<String, String> fields = e.getBindingResult().getFieldErrors().stream()
                .collect(Collectors.toMap(
                        FieldError::getField,
                        fe -> fe.getDefaultMessage() == null ? "잘못된 값입니다." : fe.getDefaultMessage(),
                        (a, b) -> a));
        Map<String, Object> body = body(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다.");
        body.put("errors", fields);
        return ResponseEntity.badRequest().body(body);
    }

    /** 가입 중복: 409 + errorCode(EMAIL_DUPLICATED / USERNAME_DUPLICATED) + errors(필드별 메시지). */
    @ExceptionHandler(DuplicateAccountException.class)
    public ResponseEntity<Map<String, Object>> handleDuplicateAccount(DuplicateAccountException e) {
        Map<String, Object> body = body(HttpStatus.CONFLICT, e.getMessage());
        body.put("errorCode", e.getErrorCode());
        body.put("errors", Map.of(e.getField(), e.getMessage()));
        if (e.getProvider() != null) {
            body.put("provider", e.getProvider());
        }
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    /** 앱이 코드로 처리하는 오류: 상태 코드 + errorCode */
    @ExceptionHandler(CodedException.class)
    public ResponseEntity<Map<String, Object>> handleCoded(CodedException e) {
        Map<String, Object> body = body(e.getStatus(), e.getMessage());
        body.put("errorCode", e.getErrorCode());
        return ResponseEntity.status(e.getStatus()).body(body);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body(HttpStatus.CONFLICT, e.getMessage()));
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<Map<String, Object>> handleBadCredentials(BadCredentialsException e) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(body(HttpStatus.UNAUTHORIZED, e.getMessage()));
    }

    /** 404, 403 등 곳곳에서 던지는 ResponseStatusException 도 같은 응답 형태로 통일한다. */
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, Object>> handleResponseStatus(ResponseStatusException e) {
        HttpStatus status = HttpStatus.valueOf(e.getStatusCode().value());
        String message = e.getReason() == null ? status.getReasonPhrase() : e.getReason();
        return ResponseEntity.status(status).body(body(status, message));
    }

    private Map<String, Object> body(HttpStatus status, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        // 문자열로 바꾸지 않고 넘겨야 JacksonTimeConfig 를 거쳐 다른 응답처럼 Z(UTC) 가 붙는다
        body.put("timestamp", LocalDateTime.now());
        body.put("status", status.value());
        body.put("message", message);
        return body;
    }
}
