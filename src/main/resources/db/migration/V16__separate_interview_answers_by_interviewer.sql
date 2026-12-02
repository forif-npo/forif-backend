-- 면접 답변을 면접관별로 나눈다. 질문은 공유하고 답변은 질문마다 면접관 한 명당 하나다.
-- 기존 답변은 작성자를 알 수 없어 interviewer_user_id를 비워 둔다. 배포 뒤 운영 DB에서 직접 채운다.
-- 면접관이 탈퇴해도 답변은 남긴다.

-- application_id FK가 옛 유니크 키를 인덱스로 쓰므로 새 키를 함께 만들면서 교체한다.
ALTER TABLE tb_staff_interview_answer
    ADD COLUMN interviewer_user_id BIGINT NULL,
    ADD UNIQUE KEY uk_staff_interview_answer_interviewer
        (application_id, interview_question_id, interviewer_user_id),
    DROP INDEX uk_staff_interview_answer,
    ADD KEY idx_staff_interview_answer_interviewer (interviewer_user_id),
    ADD CONSTRAINT fk_staff_interview_answer_interviewer
        FOREIGN KEY (interviewer_user_id) REFERENCES tb_user (user_id) ON DELETE SET NULL;

ALTER TABLE tb_staff_interview_extra_question
    ADD COLUMN created_by_user_id BIGINT NULL,
    ADD KEY idx_staff_interview_extra_question_creator (created_by_user_id),
    ADD CONSTRAINT fk_staff_interview_extra_question_creator
        FOREIGN KEY (created_by_user_id) REFERENCES tb_user (user_id) ON DELETE SET NULL;

CREATE TABLE tb_staff_interview_extra_answer (
    interview_extra_answer_id INT NOT NULL AUTO_INCREMENT,
    interview_extra_question_id INT NOT NULL,
    interviewer_user_id BIGINT NULL,
    answer TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (interview_extra_answer_id),
    UNIQUE KEY uk_staff_interview_extra_answer (interview_extra_question_id, interviewer_user_id),
    KEY idx_staff_interview_extra_answer_interviewer (interviewer_user_id),
    -- 답변이 달린 기타 질문을 지워 다른 면접관의 기록이 사라지지 않게 CASCADE를 두지 않는다.
    CONSTRAINT fk_staff_interview_extra_answer_question
        FOREIGN KEY (interview_extra_question_id)
        REFERENCES tb_staff_interview_extra_question (interview_extra_question_id),
    CONSTRAINT fk_staff_interview_extra_answer_interviewer
        FOREIGN KEY (interviewer_user_id) REFERENCES tb_user (user_id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 옛 answer 컬럼은 이전 JAR로 롤백해도 읽을 수 있도록 남긴다.
INSERT INTO tb_staff_interview_extra_answer
    (interview_extra_question_id, interviewer_user_id, answer, created_at, updated_at)
SELECT interview_extra_question_id, NULL, answer, created_at, updated_at
FROM tb_staff_interview_extra_question
WHERE answer IS NOT NULL AND TRIM(answer) <> '';

-- 열람 권한은 일 단위로 운영한다. 화면이 23:59:00으로 저장하던 값을 그날 끝으로 맞춘다.
UPDATE tb_staff_recruitment_reviewer
SET expires_at = TIMESTAMP(DATE(expires_at), '23:59:59')
-- datetime(6)이라 '23:59:00' 문자열과는 같다고 비교되지 않는다.
WHERE HOUR(expires_at) = 23 AND MINUTE(expires_at) = 59 AND SECOND(expires_at) = 0;
