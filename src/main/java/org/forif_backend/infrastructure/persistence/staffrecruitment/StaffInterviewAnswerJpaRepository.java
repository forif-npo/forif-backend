package org.forif_backend.infrastructure.persistence.staffrecruitment;

import org.forif_backend.domain.staffrecruitment.StaffInterviewAnswer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StaffInterviewAnswerJpaRepository extends JpaRepository<StaffInterviewAnswer, Integer> {

    @Query("""
            SELECT a FROM StaffInterviewAnswer a
            JOIN FETCH a.interviewer
            WHERE a.application.id = :applicationId
            """)
    List<StaffInterviewAnswer> findAllWithInterviewer(@Param("applicationId") Integer applicationId);

    @Query("""
            SELECT a FROM StaffInterviewAnswer a
            WHERE a.application.id = :applicationId AND a.interviewer.id = :interviewerId
            """)
    List<StaffInterviewAnswer> findAllByInterviewer(@Param("applicationId") Integer applicationId,
                                                    @Param("interviewerId") Long interviewerId);

    @Query("""
            SELECT a FROM StaffInterviewAnswer a
            WHERE a.application.id = :applicationId AND a.question.id = :questionId
              AND a.interviewer.id = :interviewerId
            """)
    Optional<StaffInterviewAnswer> findOne(@Param("applicationId") Integer applicationId,
                                           @Param("questionId") Integer questionId,
                                           @Param("interviewerId") Long interviewerId);

    @Query("SELECT COUNT(a) > 0 FROM StaffInterviewAnswer a WHERE a.question.id = :questionId")
    boolean existsByQuestionId(@Param("questionId") Integer questionId);
}
