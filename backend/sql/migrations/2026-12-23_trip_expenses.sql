-- 이미 운영 중인 DB(로컬 MySQL / 배포 Cloud SQL)에 이번 변경을 반영하는 SQL.
-- 새로 만드는 DB 는 pinkok_schema.sql 에 이미 들어 있으므로 실행할 필요 없다.
-- ddl-auto=update 로 서버가 이미 만들었다면 "Table already exists" 오류가 나는데, 그러면 이미 반영된 것이니 무시하면 된다.

-- 여행 경비 정산: 지출(장소별 · 그 외) + 개별 금액
CREATE TABLE expenses (
    id                BIGINT      NOT NULL AUTO_INCREMENT COMMENT '지출 ID',
    trip_id           BIGINT      NOT NULL COMMENT '여행 ID',
    itinerary_item_id BIGINT      NULL COMMENT '어느 장소(핀)에서 쓴 돈인지. 그 외 지출이거나 핀이 지워졌으면 NULL',
    title             VARCHAR(50) NOT NULL COMMENT '사용처 (핀 지출은 장소 이름이 기본값)',
    amount            BIGINT      NOT NULL COMMENT '총 금액 (원)',
    payer_user_id     BIGINT      NOT NULL COMMENT '결제한 사람',
    split_type        VARCHAR(10) NOT NULL COMMENT 'EQUAL(지금 팀원 전체로 균등) / CUSTOM(expense_shares 에 팀원별 금액)',
    created_by        BIGINT      NOT NULL COMMENT '입력한 사람 (수정·삭제 권한: 입력한 사람 또는 여행 주인)',
    created_at        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at        DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_expenses_trip (trip_id),
    CONSTRAINT fk_expenses_trip FOREIGN KEY (trip_id) REFERENCES trips (id),
    CONSTRAINT fk_expenses_item FOREIGN KEY (itinerary_item_id) REFERENCES itinerary_items (id),
    CONSTRAINT fk_expenses_payer FOREIGN KEY (payer_user_id) REFERENCES users (id),
    CONSTRAINT fk_expenses_created_by FOREIGN KEY (created_by) REFERENCES users (id)
) COMMENT='여행 경비 지출 (장소별 · 그 외)';

CREATE TABLE expense_shares (
    id         BIGINT NOT NULL AUTO_INCREMENT COMMENT '개별 부담액 ID',
    expense_id BIGINT NOT NULL COMMENT '지출 ID',
    user_id    BIGINT NOT NULL COMMENT '부담하는 팀원',
    amount     BIGINT NOT NULL COMMENT '이 사람이 부담할 금액 (원). 한 지출의 합계 = expenses.amount',
    PRIMARY KEY (id),
    UNIQUE KEY uk_expense_shares_expense_user (expense_id, user_id),
    CONSTRAINT fk_expense_shares_expense FOREIGN KEY (expense_id) REFERENCES expenses (id),
    CONSTRAINT fk_expense_shares_user FOREIGN KEY (user_id) REFERENCES users (id)
) COMMENT='개별 금액(CUSTOM) 지출의 팀원별 부담액';
