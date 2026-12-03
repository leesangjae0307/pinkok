-- 이미 운영 중인 DB(로컬 MySQL / 배포 Cloud SQL)에 이번 변경을 반영하는 SQL.
-- 새로 만드는 DB 는 pinkok_schema.sql 에 이미 들어 있으므로 실행할 필요 없다.
-- ddl-auto=update 로 서버가 이미 만들었다면 "Table already exists / Duplicate column" 오류가 나는데, 그러면 이미 반영된 것이니 무시하면 된다.

-- 1) 링크 여러 개 추출의 링크별 결과
CREATE TABLE ai_request_links (
    id              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '링크 ID',
    ai_request_id   BIGINT        NOT NULL COMMENT 'AI 요청 ID',
    url             VARCHAR(1000) NOT NULL COMMENT '추출할 링크',
    source_platform VARCHAR(20)   NULL COMMENT 'YOUTUBE / INSTAGRAM / BLOG / OTHER',
    display_order   INT           NOT NULL COMMENT '보낸 순서 (1부터)',
    status          VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / SUCCESS / FAILED',
    error_code      VARCHAR(50)   NULL COMMENT '이 링크만 실패했을 때 원인',
    place_count     INT           NULL COMMENT '이 링크에서 찾은 장소 수',
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_ai_request_links_request (ai_request_id),
    CONSTRAINT fk_ai_request_links_request FOREIGN KEY (ai_request_id) REFERENCES ai_requests (id)
) COMMENT='링크 여러 개 추출의 링크별 결과 (요청 하나에 최대 5개)';

-- 2) 장소 후보가 어느 링크에서 나왔는지
ALTER TABLE place_candidates
    ADD COLUMN source_link_id BIGINT NULL COMMENT '링크 여러 개 추출에서 이 후보가 나온 링크 ID' AFTER source_image_id,
    ADD CONSTRAINT fk_place_candidates_link FOREIGN KEY (source_link_id) REFERENCES ai_request_links (id);
