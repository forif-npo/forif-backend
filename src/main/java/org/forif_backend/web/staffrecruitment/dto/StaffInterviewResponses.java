package org.forif_backend.web.staffrecruitment.dto;

import org.forif_backend.application.staffrecruitment.dto.StaffInterviewBoardDetail;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewScheduleDetail.Slot;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewSheetDetail;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewerRecordDetail;
import org.forif_backend.application.staffrecruitment.dto.StaffRegistrationResult;
import org.forif_backend.domain.staffrecruitment.StaffInterviewStatus;

import java.time.LocalDate;
import java.util.List;

/**
 * 면접 관리 응답. 면접 시각은 날짜 + 시작 분(자정 기준)이고 길이는 slot_minutes다.
 */
public final class StaffInterviewResponses {

    private StaffInterviewResponses() {
    }

    public record SlotResponse(LocalDate date, int startMinute) {
        static SlotResponse from(Slot slot) {
            return slot == null ? null : new SlotResponse(slot.date(), slot.startMinute());
        }
    }

    public record CardResponse(
            Integer applicationId,
            String applicantName,
            SlotResponse assignedSlot,
            String firstDepartment,
            String secondDepartment,
            StaffInterviewStatus status,
            PassedDepartmentResponse passedDepartment
    ) {
    }

    /** 합격자에게 배정한 부서. 합격이 아니면 null이다. */
    public record PassedDepartmentResponse(Integer departmentId, String departmentName) {
        static PassedDepartmentResponse from(StaffInterviewSheetDetail.PassedDepartment value) {
            return value == null ? null : new PassedDepartmentResponse(value.departmentId(), value.departmentName());
        }
    }

    public record BoardResponse(Integer slotMinutes, List<CardResponse> cards, boolean resultsFinalized) {
        public static BoardResponse from(StaffInterviewBoardDetail detail) {
            return new BoardResponse(detail.slotMinutes(), detail.cards().stream()
                    .map(card -> new CardResponse(card.applicationId(), card.applicantName(),
                            SlotResponse.from(card.assignedSlot()), card.firstDepartment(),
                            card.secondDepartment(), card.status(),
                            PassedDepartmentResponse.from(card.passedDepartment())))
                    .toList(), detail.resultsFinalized());
        }
    }

    public record QuestionAnswerResponse(Integer questionId, String content, String answer) {
    }

    public record DepartmentQuestionsResponse(Integer departmentId, String departmentName,
                                              List<QuestionAnswerResponse> questions) {
    }

    public record ExtraQuestionResponse(Integer extraQuestionId, String content, String answer, boolean canEdit) {
    }

    public record SheetResponse(
            Integer applicationId,
            String applicantName,
            StaffInterviewStatus status,
            SlotResponse assignedSlot,
            Integer slotMinutes,
            List<QuestionAnswerResponse> commonQuestions,
            DepartmentQuestionsResponse firstDepartment,
            DepartmentQuestionsResponse secondDepartment,
            List<ExtraQuestionResponse> extraQuestions,
            PassedDepartmentResponse passedDepartment,
            List<AssignableDepartmentResponse> assignableDepartments,
            boolean resultsFinalized
    ) {
        public static SheetResponse from(StaffInterviewSheetDetail detail) {
            return new SheetResponse(
                    detail.applicationId(),
                    detail.applicantName(),
                    detail.status(),
                    SlotResponse.from(detail.assignedSlot()),
                    detail.slotMinutes(),
                    answers(detail.commonQuestions()),
                    department(detail.firstDepartment()),
                    department(detail.secondDepartment()),
                    detail.extraQuestions().stream()
                            .map(extra -> new ExtraQuestionResponse(extra.extraQuestionId(), extra.content(),
                                    extra.answer(), extra.canEdit()))
                            .toList(),
                    PassedDepartmentResponse.from(detail.passedDepartment()),
                    detail.assignableDepartments().stream()
                            .map(department -> new AssignableDepartmentResponse(
                                    department.departmentId(), department.departmentName()))
                            .toList(),
                    detail.resultsFinalized());
        }

        private static List<QuestionAnswerResponse> answers(List<StaffInterviewSheetDetail.QuestionAnswer> items) {
            return items.stream()
                    .map(item -> new QuestionAnswerResponse(item.questionId(), item.content(), item.answer()))
                    .toList();
        }

        private static DepartmentQuestionsResponse department(StaffInterviewSheetDetail.DepartmentQuestions value) {
            return value == null ? null : new DepartmentQuestionsResponse(
                    value.departmentId(), value.departmentName(), answers(value.questions()));
        }
    }

    public record AssignableDepartmentResponse(Integer departmentId, String departmentName) {
    }

    public record InterviewerAnswerResponse(Integer questionId, String answer) {
    }

    public record InterviewerExtraAnswerResponse(Integer extraQuestionId, String answer) {
    }

    /** 면접관 한 명의 답변. 질문 내용은 기록지의 질문 ID로 찾는다. */
    public record InterviewerRecordResponse(
            Long interviewerId,
            String interviewerName,
            List<InterviewerAnswerResponse> answers,
            List<InterviewerExtraAnswerResponse> extraAnswers
    ) {
        public static InterviewerRecordResponse from(StaffInterviewerRecordDetail detail) {
            return new InterviewerRecordResponse(
                    detail.interviewerId(),
                    detail.interviewerName(),
                    detail.answers().stream()
                            .map(item -> new InterviewerAnswerResponse(item.questionId(), item.answer()))
                            .toList(),
                    detail.extraAnswers().stream()
                            .map(item -> new InterviewerExtraAnswerResponse(item.extraQuestionId(), item.answer()))
                            .toList());
        }
    }

    /** 합격자 운영진 등록 결과. 이름 목록은 지원서에 적힌 이름이다. */
    public record StaffRegistrationResponse(
            int actYear,
            int actSemester,
            List<String> registered,
            List<String> alreadyMembers,
            List<String> withdrawn
    ) {
        public static StaffRegistrationResponse from(StaffRegistrationResult result) {
            return new StaffRegistrationResponse(result.actYear(), result.actSemester(),
                    result.registered(), result.alreadyMembers(), result.withdrawn());
        }
    }
}
