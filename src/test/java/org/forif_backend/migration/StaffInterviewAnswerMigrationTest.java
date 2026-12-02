package org.forif_backend.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
class StaffInterviewAnswerMigrationTest {

    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.46");

    @Test
    void 기존_답변을_보존하고_면접관_한_명당_답변_하나만_허용한다() {
        flyway("15").migrate();
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()));
        jdbc.update("""
                INSERT INTO tb_user (created_at, updated_at, user_id, email)
                VALUES (NOW(6), NOW(6), 20260001, 'a@example.com'), (NOW(6), NOW(6), 20260002, 'b@example.com')
                """);
        jdbc.update("""
                INSERT INTO tb_staff_recruitment
                    (recruitment_id, act_year, act_semester, title, status, version, created_at, updated_at)
                VALUES (1, 2027, 1, '2027-1', 'CLOSED', 0, NOW(6), NOW(6))
                """);
        jdbc.update("""
                INSERT INTO tb_staff_application
                    (application_id, recruitment_id, applicant_name, applicant_email, status,
                     submitted_at, created_at, updated_at)
                VALUES (1, 1, '가지원', 'c@example.com', 'SUBMITTED', NOW(6), NOW(6), NOW(6))
                """);
        jdbc.update("""
                INSERT INTO tb_staff_interview_question
                    (interview_question_id, recruitment_id, content, display_order, created_at, updated_at)
                VALUES (1, 1, '지원 동기', 1, NOW(6), NOW(6))
                """);
        jdbc.update("""
                INSERT INTO tb_staff_interview_answer
                    (application_id, interview_question_id, answer, created_at, updated_at)
                VALUES (1, 1, '기존 답변', NOW(6), NOW(6))
                """);
        jdbc.update("""
                INSERT INTO tb_staff_interview_extra_question
                    (interview_extra_question_id, application_id, content, answer, display_order, created_at, updated_at)
                VALUES (1, 1, '기타 1', '기존 기타 답변', 1, NOW(6), NOW(6)),
                       (2, 1, '기타 2', NULL, 2, NOW(6), NOW(6))
                """);
        jdbc.update("""
                INSERT INTO tb_staff_recruitment_reviewer
                    (recruitment_id, user_id, granted_by, granted_at, expires_at, created_at, updated_at)
                VALUES (1, 20260001, 20260002, NOW(6), '2027-02-28 23:59:00', NOW(6), NOW(6)),
                       (1, 20260002, 20260002, NOW(6), '2027-02-28 10:30:00', NOW(6), NOW(6))
                """);

        flyway("16").migrate();

        assertThat(jdbc.queryForObject("""
                SELECT answer FROM tb_staff_interview_answer WHERE interviewer_user_id IS NULL
                """, String.class)).isEqualTo("기존 답변");
        assertThat(jdbc.queryForList("""
                SELECT CONCAT(interview_extra_question_id, ':', answer) FROM tb_staff_interview_extra_answer
                WHERE interviewer_user_id IS NULL
                """, String.class)).containsExactly("1:기존 기타 답변");
        assertThat(jdbc.queryForList("""
                SELECT DATE_FORMAT(expires_at, '%H:%i:%s') FROM tb_staff_recruitment_reviewer ORDER BY user_id
                """, String.class)).containsExactly("23:59:59", "10:30:00");

        // 기존 답변을 특정 회원의 것으로 채운 뒤에도 다른 면접관은 같은 질문에 따로 적을 수 있다.
        jdbc.update("UPDATE tb_staff_interview_answer SET interviewer_user_id = 20260001");
        insertAnswer(jdbc, 20260002L);
        assertThatThrownBy(() -> insertAnswer(jdbc, 20260002L)).isInstanceOf(DuplicateKeyException.class);

        jdbc.update("DELETE FROM tb_staff_recruitment_reviewer");
        jdbc.update("DELETE FROM tb_user WHERE user_id = 20260002");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM tb_staff_interview_answer", Integer.class)).isEqualTo(2);
    }

    private void insertAnswer(JdbcTemplate jdbc, Long interviewerId) {
        jdbc.update("""
                INSERT INTO tb_staff_interview_answer
                    (application_id, interview_question_id, interviewer_user_id, answer, created_at, updated_at)
                VALUES (1, 1, ?, '새 답변', NOW(6), NOW(6))
                """, interviewerId);
    }

    private Flyway flyway(String target) {
        return Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration")
                .target(target)
                .load();
    }
}
