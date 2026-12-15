-- 이미 운영 중인 DB(로컬 MySQL / 배포 Cloud SQL)에 이번 변경을 반영하는 SQL.
-- 새로 만드는 DB 는 pinkok_schema.sql 에 이미 들어 있으므로 실행할 필요 없다.
-- ddl-auto=update 로 서버가 이미 만들었다면 "Duplicate column" 오류가 나는데, 그러면 이미 반영된 것이니 무시하면 된다.

-- PinLog 옵션: 장소 이름 표시 · 배경음악 · 현장음 (기존 PinLog 는 표시 없음, 음악 없음)
ALTER TABLE pinlogs
    ADD COLUMN show_place_labels   TINYINT(1)  NOT NULL DEFAULT 0 COMMENT '완성 영상에 클립마다 장소 이름 표시' AFTER style_code,
    ADD COLUMN bgm_track           VARCHAR(30) NULL COMMENT '배경음악 곡 코드 (SUNNY …). NULL 이면 배경음악 없음' AFTER show_place_labels,
    ADD COLUMN keep_original_audio TINYINT(1)  NOT NULL DEFAULT 1 COMMENT '배경음악과 함께 클립 원래 소리를 줄여서 남길지' AFTER bgm_track;
