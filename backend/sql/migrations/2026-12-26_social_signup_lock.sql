-- 이미 운영 중인 DB(로컬 MySQL / 배포 Cloud SQL)에 이번 변경을 반영하는 SQL.
-- ddl-auto=update 로 서버가 이미 만들었다면 "Table already exists" 오류가 나는데, 그러면 이미 반영된 것이니 무시하면 된다.

-- 같은 소셜 계정의 동시 가입 방지용 잠금
CREATE TABLE social_signup_locks (
    lock_key CHAR(64) NOT NULL COMMENT '제공자+소셜 ID 의 SHA-256 (원문은 저장하지 않음)',
    PRIMARY KEY (lock_key)
) COMMENT='같은 소셜 계정의 동시 가입 방지용 잠금';
