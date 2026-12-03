package org.forif_backend.domain.staffrecruitment;

import java.util.List;
import java.util.Optional;

/** 면접 진행 기록 저장소. 상태·질문 답변·기타 질문을 함께 다룬다. */
public interface StaffInterviewRecordRepository {

    List<StaffInterviewRecord> findRecordsByRecruitmentId(Integer recruitmentId);

    Optional<StaffInterviewRecord> findRecordByApplicationId(Integer applicationId);

    StaffInterviewRecord saveRecord(StaffInterviewRecord record);

    /** 회장단 비교용. 작성자를 모르는 답변은 빼고 면접관과 함께 읽는다. */
    List<StaffInterviewAnswer> findAnswersWithInterviewer(Integer applicationId);

    List<StaffInterviewAnswer> findAnswersByInterviewer(Integer applicationId, Long interviewerId);

    Optional<StaffInterviewAnswer> findAnswer(Integer applicationId, Integer questionId, Long interviewerId);

    boolean existsAnswerByQuestionId(Integer questionId);

    StaffInterviewAnswer saveAnswer(StaffInterviewAnswer answer);

    void deleteAnswer(StaffInterviewAnswer answer);

    List<StaffInterviewExtraQuestion> findExtraQuestionsByApplicationId(Integer applicationId);

    Optional<StaffInterviewExtraQuestion> findExtraQuestionById(Integer extraQuestionId);

    StaffInterviewExtraQuestion saveExtraQuestion(StaffInterviewExtraQuestion extraQuestion);

    void deleteExtraQuestion(StaffInterviewExtraQuestion extraQuestion);

    /** 회장단 비교용. 작성자를 모르는 답변은 빼고 면접관과 함께 읽는다. */
    List<StaffInterviewExtraAnswer> findExtraAnswersWithInterviewer(Integer applicationId);

    List<StaffInterviewExtraAnswer> findExtraAnswersByInterviewer(Integer applicationId, Long interviewerId);

    Optional<StaffInterviewExtraAnswer> findExtraAnswer(Integer extraQuestionId, Long interviewerId);

    boolean existsExtraAnswerByOthers(Integer extraQuestionId, Long interviewerId);

    StaffInterviewExtraAnswer saveExtraAnswer(StaffInterviewExtraAnswer answer);

    void deleteExtraAnswer(StaffInterviewExtraAnswer answer);

    void flush();
}
