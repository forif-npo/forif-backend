package org.forif_backend.application.staffrecruitment.dto;

import org.forif_backend.application.staffrecruitment.dto.StaffInterviewScheduleDetail.Slot;
import org.forif_backend.domain.staffrecruitment.StaffInterviewStatus;

import java.util.List;

/**
 * 면접 관리 보드. 면접 결과와 운영진 등록 완료 상태를 포함한다.
 * 면접 길이는 slotMinutes이고, 면접 일정이 없는 회차면 null이다.
 */
public record StaffInterviewBoardDetail(
        Integer slotMinutes,
        List<Card> cards,
        boolean resultsFinalized,
        boolean staffRegistrationCompleted
) {

    public record Card(
            Integer applicationId,
            String applicantName,
            Slot assignedSlot,
            String firstDepartment,
            String secondDepartment,
            StaffInterviewStatus status,
            /** 합격자에게 배정한 부서. 합격이 아니면 null이다. */
            StaffInterviewSheetDetail.PassedDepartment passedDepartment
    ) {
    }
}
