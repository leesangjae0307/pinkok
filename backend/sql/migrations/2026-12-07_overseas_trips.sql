-- 이미 운영 중인 DB(로컬 MySQL / 배포 Cloud SQL)에 이번 변경을 반영하는 SQL.
-- 새로 만드는 DB 는 pinkok_schema.sql 에 이미 들어 있으므로 실행할 필요 없다.
-- ddl-auto=update 로 서버가 이미 만들었다면 "Duplicate column / Duplicate key name" 오류가 나는데, 그러면 이미 반영된 것이니 무시하면 된다.

-- 1) 여행: 국내/해외 (기존 여행은 전부 국내)
ALTER TABLE trips
    ADD COLUMN trip_scope   VARCHAR(10) NOT NULL DEFAULT 'DOMESTIC' COMMENT 'DOMESTIC(국내, 카카오맵) / OVERSEAS(해외, 구글맵)' AFTER region,
    ADD COLUMN country_code CHAR(2)     NULL COMMENT '해외 여행의 나라 코드 (JP, FR …). 선택' AFTER trip_scope;

-- 2) 장소: 구글 장소 ID · 나라 코드
ALTER TABLE places
    ADD COLUMN google_place_id VARCHAR(100) NULL COMMENT '구글 장소 ID (해외 여행에서 구글로 찾은 장소)' AFTER kakao_place_id,
    ADD COLUMN country_code    CHAR(2)      NULL COMMENT '나라 코드 (KR, JP …)' AFTER google_place_id,
    ADD UNIQUE KEY uk_places_google (google_place_id);

-- 3) 카카오로 찾은 기존 장소는 한국으로 채운다
UPDATE places SET country_code = 'KR' WHERE kakao_place_id IS NOT NULL AND country_code IS NULL;
