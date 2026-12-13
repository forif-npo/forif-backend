-- 참가 신청에서 부문/별도 팀 희망을 받고, 팀은 운영진이 대회 시작 전 편성한다.
ALTER TABLE tb_hackathon_participant
    ADD COLUMN competition_type VARCHAR(20) NOT NULL DEFAULT 'HACKATHON',
    ADD COLUMN independent_team BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN preferred_teammates TEXT NULL;

ALTER TABLE tb_hackathon_team
    ADD COLUMN management_label VARCHAR(100) NOT NULL DEFAULT '기존 팀';

UPDATE tb_hackathon_team
SET management_label = name;

ALTER TABLE tb_hackathon_team
    MODIFY COLUMN leader_id BIGINT NULL;

UPDATE tb_hackathon_event
SET status = CASE
    WHEN status = 'TEAM_BUILDING' AND starts_at <= CURRENT_TIMESTAMP THEN 'IN_PROGRESS'
    WHEN status = 'TEAM_BUILDING' THEN 'RECRUITING'
    ELSE status
END;

ALTER TABLE tb_hackathon_event
    MODIFY COLUMN status ENUM('ENDED','IN_PROGRESS','JUDGING','RECRUITING')
        CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL,
    DROP COLUMN team_building_starts_at,
    DROP COLUMN team_building_ends_at;
