package org.forif_backend.application.staffrecruitment.dto;

import org.forif_backend.application.staffrecruitment.dto.StaffInterviewScheduleDetail.Slot;
import org.forif_backend.domain.staffrecruitment.StaffInterviewStatus;

import java.util.List;

/**
 * 면접자 한 명의 면접 기록지. 질문은 모든 면접관이 같고 답변은 조회한 사람 본인의 것만 담는다.
 * 지원서 내용은 기존 지원서 상세 API로 따로 읽는다.
 * 부서 질문은 그 지원자의 1지망·2지망 부서 것만 담는다.
 */
public record StaffInterviewSheetDetail(
        Integer applicationId,
        String applicantName,
        StaffInterviewStatus status,
        Slot assignedSlot,
        Integer slotMinutes,
        List<QuestionAnswer> commonQuestions,
        DepartmentQuestions firstDepartment,
        DepartmentQuestions secondDepartment,
        List<ExtraQuestion> extraQuestions,
        /** 합격자에게 배정한 부서. 합격이 아니면 null이다. */
        PassedDepartment passedDepartment,
        /** 이 모집 회차에서 합격자에게 배정할 수 있는 전체 부서. */
        List<AssignableDepartment> assignableDepartments,
        boolean resultsFinalized
) {

    public record QuestionAnswer(Integer questionId, String content, String answer) {
    }

    public record DepartmentQuestions(Integer departmentId, String departmentName, List<QuestionAnswer> questions) {
    }

    /** canEdit은 조회한 사람이 질문을 고치거나 지울 수 있는지다. 만든 사람과 회장단만 가능하다. */
    public record ExtraQuestion(Integer extraQuestionId, String content, String answer, boolean canEdit) {
    }

    public record PassedDepartment(Integer departmentId, String departmentName) {
    }

    public record AssignableDepartment(Integer departmentId, String departmentName) {
    }
}
