-- 합격자 운영진 등록을 회차당 한 번만 허용한다.
ALTER TABLE tb_staff_recruitment
    ADD COLUMN staff_registration_completed_at DATETIME(6) NULL;

-- 기존에 모든 활성 합격자가 해당 학기 운영진 명단에 올라간 회차는 완료로 표시한다.
UPDATE tb_staff_recruitment recruitment
SET staff_registration_completed_at = CURRENT_TIMESTAMP(6)
WHERE EXISTS (
    SELECT 1
    FROM tb_staff_interview_record interview_record
    JOIN tb_staff_application application
      ON application.application_id = interview_record.application_id
    WHERE application.recruitment_id = recruitment.recruitment_id
      AND interview_record.status = 'PASSED'
      AND application.applicant_user_id IS NOT NULL
)
AND recruitment.status = 'CLOSED'
AND recruitment.interview_results_finalized_at IS NOT NULL
AND NOT EXISTS (
    SELECT 1
    FROM tb_staff_interview_record interview_record
    JOIN tb_staff_application application
      ON application.application_id = interview_record.application_id
    WHERE application.recruitment_id = recruitment.recruitment_id
      AND interview_record.status = 'PASSED'
      AND application.applicant_user_id IS NOT NULL
      AND NOT EXISTS (
          SELECT 1
          FROM tb_forif_team team
          WHERE team.user_id = application.applicant_user_id
            AND team.act_year = recruitment.act_year
            AND team.act_semester = recruitment.act_semester
      )
);
