-- 한 대회 회차 안에서 해커톤과 아이디어톤의 평가 기준을 분리한다.
ALTER TABLE tb_hackathon_evaluation_criterion
    ADD COLUMN competition_type VARCHAR(20) NOT NULL DEFAULT 'HACKATHON',
    DROP INDEX `UKeu54l44ov4tb326my2ohl3xtu`,
    DROP INDEX `UKfeupvk4h0ewsqdnmkruosq327`,
    ADD UNIQUE KEY uk_hackathon_criterion_type_order
        (hackathon_id, competition_type, display_order),
    ADD UNIQUE KEY uk_hackathon_criterion_type_name
        (hackathon_id, competition_type, name);

-- 기존 공통 기준을 아이디어톤에도 복제해 과거 회차의 양쪽 팀 평가와 점수 기록을 보존한다.
INSERT INTO tb_hackathon_evaluation_criterion
    (created_at, updated_at, description, display_order, max_score, name, weight, hackathon_id, competition_type)
SELECT created_at, updated_at, description, display_order, max_score, name, weight, hackathon_id, 'IDEATHON'
FROM tb_hackathon_evaluation_criterion
WHERE competition_type = 'HACKATHON';

-- 기존 아이디어톤 평가 점수가 복제된 아이디어톤 기준을 참조하게 한다.
UPDATE tb_hackathon_evaluation_score evaluation_score
JOIN tb_hackathon_evaluation evaluation
  ON evaluation.evaluation_id = evaluation_score.evaluation_id
JOIN tb_hackathon_team team
  ON team.hackathon_team_id = evaluation.target_team_id
JOIN tb_hackathon_evaluation_criterion old_criterion
  ON old_criterion.criterion_id = evaluation_score.criterion_id
 AND old_criterion.competition_type = 'HACKATHON'
JOIN tb_hackathon_evaluation_criterion ideathon_criterion
  ON ideathon_criterion.hackathon_id = old_criterion.hackathon_id
 AND ideathon_criterion.competition_type = 'IDEATHON'
 AND ideathon_criterion.display_order = old_criterion.display_order
 AND ideathon_criterion.name = old_criterion.name
SET evaluation_score.criterion_id = ideathon_criterion.criterion_id
WHERE team.competition_type = 'IDEATHON';
