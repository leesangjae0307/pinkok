package com.example.pinkok_backend.repository;

import com.example.pinkok_backend.entity.EmailVerification;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface EmailVerificationRepository extends JpaRepository<EmailVerification, Long> {

    /** 그 이메일의 가장 최근 인증번호 (쓴 것 포함 - 재발송 대기 시간을 재는 데 쓴다). */
    Optional<EmailVerification> findFirstByEmailOrderByIdDesc(String email);

    /** 그 이메일의 가장 최근 인증번호 중 아직 안 쓴 것. */
    Optional<EmailVerification> findFirstByEmailAndUsedAtIsNullOrderByIdDesc(String email);

    List<EmailVerification> findAllByEmailAndUsedAtIsNull(String email);

    Optional<EmailVerification> findByVerificationTokenHashAndUsedAtIsNull(String verificationTokenHash);

    long countByEmailAndCreatedAtAfter(String email, LocalDateTime after);

    long countByRequestIpAndCreatedAtAfter(String requestIp, LocalDateTime after);
}
