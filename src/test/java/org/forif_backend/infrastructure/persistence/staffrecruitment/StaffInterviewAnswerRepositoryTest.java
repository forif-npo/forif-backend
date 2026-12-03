package org.forif_backend.infrastructure.persistence.staffrecruitment;

import jakarta.persistence.EntityManager;
import org.forif_backend.common.config.JpaAuditingConfig;
import org.forif_backend.domain.staffrecruitment.*;
import org.forif_backend.domain.user.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import({JpaAuditingConfig.class, StaffInterviewRecordRepositoryImpl.class})
class StaffInterviewAnswerRepositoryTest {

    private static final Long MINE = 1L;
    private static final Long OTHER = 2L;

    @Autowired private EntityManager entityManager;
    @Autowired private StaffInterviewRecordRepositoryImpl repository;

    private Integer applicationId;
    private Integer questionId;
    private Integer extraId;
    private Integer legacyExtraId;

    @BeforeEach
    void setUp() {
        LocalDateTime now = LocalDateTime.now();
        User mine = user(MINE, "가면접관");
        User other = user(OTHER, "나면접관");
        StaffRecruitment recruitment = StaffRecruitment.create(2027, 1, "2027-1", null, null,
                now.minusDays(1), now.plusDays(1));
        entityManager.persist(recruitment);
        recruitment.publish();
        StaffApplication application = StaffApplication.submit(
                recruitment, null, "가지원", "a@example.com", null, null, now);
        entityManager.persist(application);
        StaffInterviewQuestion question = StaffInterviewQuestion.create(recruitment, null, "지원 동기", 1);
        entityManager.persist(question);
        entityManager.persist(StaffInterviewAnswer.create(application, question, mine, "내 답변"));
        entityManager.persist(StaffInterviewAnswer.create(application, question, other, "남의 답변"));
        entityManager.persist(StaffInterviewAnswer.create(application, question, null, "작성자 모름"));

        StaffInterviewExtraQuestion extra = StaffInterviewExtraQuestion.create(application, mine, "기타", 1);
        StaffInterviewExtraQuestion legacy = StaffInterviewExtraQuestion.create(application, null, "옛 기타", 2);
        entityManager.persist(extra);
        entityManager.persist(legacy);
        entityManager.persist(StaffInterviewExtraAnswer.create(extra, mine, "내 기타"));
        entityManager.persist(StaffInterviewExtraAnswer.create(legacy, null, "작성자 모름"));
        entityManager.flush();
        entityManager.clear();

        applicationId = application.getId();
        questionId = question.getId();
        extraId = extra.getId();
        legacyExtraId = legacy.getId();
    }

    @Test
    void 본인_답변만_조회한다() {
        assertThat(repository.findAnswersByInterviewer(applicationId, MINE))
                .extracting(StaffInterviewAnswer::getAnswer).containsExactly("내 답변");
        assertThat(repository.findAnswer(applicationId, questionId, OTHER))
                .hasValueSatisfying(answer -> assertThat(answer.getAnswer()).isEqualTo("남의 답변"));
        assertThat(repository.findExtraAnswersByInterviewer(applicationId, MINE))
                .extracting(StaffInterviewExtraAnswer::getAnswer).containsExactly("내 기타");
        assertThat(repository.findExtraAnswersByInterviewer(applicationId, OTHER)).isEmpty();
    }

    @Test
    void 비교는_작성자를_아는_답변만_모두_읽는다() {
        assertThat(repository.findAnswersWithInterviewer(applicationId))
                .extracting(answer -> answer.getInterviewer().getUserName())
                .containsExactlyInAnyOrder("가면접관", "나면접관");
        assertThat(repository.findExtraAnswersWithInterviewer(applicationId))
                .extracting(StaffInterviewExtraAnswer::getAnswer).containsExactly("내 기타");
    }

    @Test
    void 작성자를_모르는_답변도_다른_사람의_답변으로_본다() {
        assertThat(repository.existsExtraAnswerByOthers(extraId, MINE)).isFalse();
        assertThat(repository.existsExtraAnswerByOthers(extraId, OTHER)).isTrue();
        assertThat(repository.existsExtraAnswerByOthers(legacyExtraId, MINE)).isTrue();
    }

    private User user(Long id, String name) {
        User user = User.createUser(id, name, id + "@example.com", "0100000000" + id, "예시 학과");
        entityManager.persist(user);
        return user;
    }
}
