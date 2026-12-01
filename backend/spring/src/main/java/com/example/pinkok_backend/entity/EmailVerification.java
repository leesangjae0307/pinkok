package com.example.pinkok_backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 회원가입 이메일 인증 한 번의 시도. 이메일로 보낸 인증번호 → 맞으면 인증 완료 토큰 → 가입할 때 함께 보냄.
 *
 * <p>아직 가입 전이라 사용자(users)와 잇지 않고 이메일 주소로 묶는다.
 * 인증번호와 토큰 모두 원문은 저장하지 않고 해시만 저장한다.
 */
@Entity
@Table(name = "email_verifications", indexes = {
        @Index(name = "idx_email_verifications_email", columnList = "email, created_at"),
        @Index(name = "idx_email_verifications_token", columnList = "verification_token_hash"),
        @Index(name = "idx_email_verifications_ip", columnList = "request_ip, created_at")
})
@Getter
@Setter
public class EmailVerification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String email;

    /** 6자리 인증번호의 해시. */
    @Column(name = "code_hash", nullable = false, length = 64)
    private String codeHash;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    /** 틀린 횟수. 한도를 넘으면 이 인증번호는 더 이상 쓸 수 없다. */
    @Column(nullable = false)
    private int attempts;

    /** 인증번호를 맞춘 뒤 발급한 인증 완료 토큰의 해시. 가입할 때 이 토큰을 보낸다. */
    @Column(name = "verification_token_hash", length = 64)
    private String verificationTokenHash;

    @Column(name = "verification_token_expires_at")
    private LocalDateTime verificationTokenExpiresAt;

    /** 인증번호를 요청한 IP. IP 별 하루 발송 한도를 세는 데 쓴다. */
    @Column(name = "request_ip", length = 45)
    private String requestIp;

    /** 가입에 썼거나, 새 인증번호가 발급돼서 무효가 되면 채워짐. */
    @Column(name = "used_at")
    private LocalDateTime usedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
