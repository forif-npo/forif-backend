-- 삭제된 해커톤의 회차는 다음 회차 계산과 활성 회차 유일성에서 제외한다.
ALTER TABLE tb_hackathon_event
    DROP INDEX `UKafo62mke1m347a969pru2au9a`,
    DROP INDEX `uk_hackathon_event_round`,
    ADD COLUMN `active_event_round` int
        GENERATED ALWAYS AS (if((`deleted_at` is null), `event_round`, NULL)) STORED,
    ADD UNIQUE KEY `uk_hackathon_event_active_round` (`active_event_round`);
