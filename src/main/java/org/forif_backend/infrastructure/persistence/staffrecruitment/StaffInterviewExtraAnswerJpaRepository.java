package org.forif_backend.infrastructure.persistence.staffrecruitment;

import org.forif_backend.domain.staffrecruitment.StaffInterviewExtraAnswer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface StaffInterviewExtraAnswerJpaRepository extends JpaRepository<StaffInterviewExtraAnswer, Integer> {

    @Query("""
            SELECT a FROM StaffInterviewExtraAnswer a
            JOIN FETCH a.interviewer
            WHERE a.extraQuestion.application.id = :applicationId
            """)
    List<StaffInterviewExtraAnswer> findAllWithInterviewer(@Param("applicationId") Integer applicationId);

    @Query("""
            SELECT a FROM StaffInterviewExtraAnswer a
            WHERE a.extraQuestion.application.id = :applicationId AND a.interviewer.id = :interviewerId
            """)
    List<StaffInterviewExtraAnswer> findAllByInterviewer(@Param("applicationId") Integer applicationId,
                                                         @Param("interviewerId") Long interviewerId);

    @Query("""
            SELECT a FROM StaffInterviewExtraAnswer a
            WHERE a.extraQuestion.id = :extraQuestionId AND a.interviewer.id = :interviewerId
            """)
    Optional<StaffInterviewExtraAnswer> findOne(@Param("extraQuestionId") Integer extraQuestionId,
                                                @Param("interviewerId") Long interviewerId);

    /** 작성자를 모르는 답변도 다른 사람의 기록으로 본다. */
    @Query("""
            SELECT COUNT(a) > 0 FROM StaffInterviewExtraAnswer a
            WHERE a.extraQuestion.id = :extraQuestionId
              AND (a.interviewer IS NULL OR a.interviewer.id <> :interviewerId)
            """)
    boolean existsByOthers(@Param("extraQuestionId") Integer extraQuestionId,
                           @Param("interviewerId") Long interviewerId);
}
