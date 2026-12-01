package com.example.pinkok_backend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * 회원가입 이메일 인증번호를 보낸다.
 *
 * <p>SMTP({@code spring.mail.host})가 설정돼 있으면 실제로 보내고, 설정이 없으면(개발 중) 메일 대신
 * 서버 로그에 인증번호를 남긴다.
 *
 * <p>비밀번호 재설정({@link PasswordResetMailer})과 달리 발송 실패를 숨기지 않는다. 가입 화면에서는
 * 메일이 안 갔다는 걸 알아야 사용자가 다시 받거나 주소를 고칠 수 있기 때문이다 (가입 여부가 새는 문제는 없다).
 */
@Component
public class SignupCodeMailer {

    private static final Logger log = LoggerFactory.getLogger(SignupCodeMailer.class);

    private final ObjectProvider<JavaMailSender> mailSender;
    private final String from;

    public SignupCodeMailer(ObjectProvider<JavaMailSender> mailSender,
                            @Value("${app.mail.from:}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    public void sendCode(String to, String code, long validMinutes) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            log.warn("[메일 미설정] {} 의 회원가입 인증번호: {}", to, code);
            return;
        }
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            if (!from.isBlank()) {
                message.setFrom(from);
            }
            message.setTo(to);
            message.setSubject("[PinKok] 회원가입 인증번호");
            message.setText("인증번호: " + code + "\n\n"
                    + validMinutes + "분 안에 앱에 입력해 주세요. 본인이 요청하지 않았다면 이 메일을 무시해도 됩니다.");
            sender.send(message);
        } catch (RuntimeException e) {
            log.error("회원가입 인증 메일 발송 실패 (to={})", to, e);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "인증 메일을 보내지 못했어요. 이메일 주소를 확인하고 잠시 후 다시 시도해 주세요.");
        }
    }
}
