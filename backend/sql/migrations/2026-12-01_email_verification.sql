-- 이미 운영 중인 DB(로컬 MySQL / 배포 Cloud SQL)에 이번 변경을 반영하는 SQL.
-- 새로 만드는 DB 는 pinkok_schema.sql 에 이미 들어 있으므로 실행할 필요 없다.
-- ddl-auto=update 로 서버가 이미 만들었다면 "Table already exists" 오류가 나는데, 그러면 이미 반영된 것이니 무시하면 된다.
-- 기존 회원(users)은 건드리지 않는다. 인증은 새로 가입할 때만 확인하고 로그인에는 확인하지 않는다.

-- 회원가입 이메일 인증
CREATE TABLE email_verifications (
    id                            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '이메일 인증 시도 ID',
    email                         VARCHAR(255) NOT NULL COMMENT '인증할 이메일 (소문자로 저장, 가입 전이라 users 와 잇지 않음)',
    code_hash                     CHAR(64)     NOT NULL COMMENT '이메일로 보낸 6자리 인증번호의 해시 (원문은 저장하지 않음)',
    expires_at                    DATETIME     NOT NULL COMMENT '인증번호 만료 시각 (발송 후 10분)',
    attempts                      INT          NOT NULL DEFAULT 0 COMMENT '인증번호를 틀린 횟수 (5회 넘으면 무효)',
    verification_token_hash       CHAR(64)     NULL COMMENT '인증번호를 맞춘 뒤 발급한 인증 완료 토큰의 해시 (가입할 때 보냄)',
    verification_token_expires_at DATETIME     NULL COMMENT '인증 완료 토큰 만료 시각 (30분)',
    request_ip                    VARCHAR(45)  NULL COMMENT '인증번호를 요청한 IP (IP 별 하루 발송 한도용)',
    used_at                       DATETIME     NULL COMMENT '가입에 썼거나 새 인증번호가 발급돼 무효가 된 시각',
    created_at                    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_email_verifications_email (email, created_at),
    KEY idx_email_verifications_token (verification_token_hash),
    KEY idx_email_verifications_ip (request_ip, created_at)
) COMMENT='회원가입 이메일 인증 (인증번호 → 인증 완료 토큰 → 가입)';
