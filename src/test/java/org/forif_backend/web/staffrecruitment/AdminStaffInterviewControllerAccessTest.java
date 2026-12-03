package org.forif_backend.web.staffrecruitment;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.forif_backend.application.staff.StaffAccountService;
import org.forif_backend.application.staffrecruitment.StaffInterviewBoardService;
import org.forif_backend.application.staffrecruitment.StaffInterviewStaffRegistrationService;
import org.forif_backend.application.staffrecruitment.StaffReviewerService;
import org.forif_backend.common.exception.ErrorCode;
import org.forif_backend.common.exception.ForifException;
import org.forif_backend.domain.staffrecruitment.StaffInterviewStatus;
import org.forif_backend.web.staffrecruitment.dto.StaffInterviewRequests.*;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AdminStaffInterviewControllerAccessTest {

    private static final Long USER_ID = 7L;

    private final StaffInterviewBoardService boardService = mock(StaffInterviewBoardService.class);
    private final StaffInterviewStaffRegistrationService registrationService =
            mock(StaffInterviewStaffRegistrationService.class);
    private final StaffAccountService staffAccountService = mock(StaffAccountService.class);
    private final StaffReviewerService staffReviewerService = mock(StaffReviewerService.class);
    private final AdminStaffInterviewController controller = new AdminStaffInterviewController(
            boardService, registrationService, staffAccountService, staffReviewerService);

    @Test
    void 열람_권한이_없으면_면접_기록을_보거나_쓸_수_없다() {
        doThrow(new ForifException(ErrorCode.STAFF_REVIEWER_NOT_ALLOWED))
                .when(staffReviewerService).requireApplicationAccess(USER_ID, 1);

        assertDenied(ErrorCode.STAFF_REVIEWER_NOT_ALLOWED, List.of(
                () -> controller.board(USER_ID, 1),
                () -> controller.sheet(USER_ID, 1, 2),
                () -> controller.saveAnswer(USER_ID, 1, 2, 3, new AnswerRequest("답변")),
                () -> controller.addExtra(USER_ID, 1, 2, new ExtraQuestionCreateRequest("질문")),
                () -> controller.updateExtra(USER_ID, 1, 2, 3, new ExtraQuestionUpdateRequest(null, "답변")),
                () -> controller.deleteExtra(USER_ID, 1, 2, 3)));
    }

    @Test
    void 열람자라도_회장단이_아니면_비교와_결과_결정은_할_수_없다() {
        doThrow(new ForifException(ErrorCode.INSUFFICIENT_PERMISSION))
                .when(staffAccountService).requirePresidentTeam(USER_ID);

        assertDenied(ErrorCode.INSUFFICIENT_PERMISSION, List.of(
                () -> controller.interviewerRecords(USER_ID, 1, 2),
                () -> controller.changeStatus(USER_ID, 1, 2, new StatusRequest(StaffInterviewStatus.DONE, null)),
                () -> controller.finalizeResults(USER_ID, 1),
                () -> controller.registerPassedApplicants(USER_ID, 1)));
    }

    private void assertDenied(ErrorCode errorCode, List<ThrowingCallable> calls) {
        calls.forEach(call -> assertThatThrownBy(call)
                .isInstanceOf(ForifException.class)
                .hasFieldOrPropertyWithValue("errorCode", errorCode));
        verifyNoInteractions(boardService, registrationService);
    }
}
