package org.forif_backend.application.staffrecruitment;

import org.forif_backend.application.staff.StaffAccountService;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewBoardDetail;
import org.forif_backend.application.staffrecruitment.dto.StaffInterviewSheetDetail;
import org.forif_backend.common.exception.ErrorCode;
import org.forif_backend.common.exception.ForifException;
import org.forif_backend.domain.staffrecruitment.*;
import org.forif_backend.domain.user.User;
import org.forif_backend.domain.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StaffInterviewBoardServiceTest {

    private static final Integer RECRUITMENT_ID = 12;
    private static final Integer APPLICATION_ID = 101;
    private static final Long PRESIDENT_ID = 1L;
    private static final Long REVIEWER_ID = 2L;
    private static final Integer SW = 31;
    private static final Integer PLANNING = 32;
    private static final Integer DESIGN = 33;

    @Mock private StaffRecruitmentRepository staffRecruitmentRepository;
    @Mock private StaffApplicationRepository staffApplicationRepository;
    @Mock private StaffInterviewPlanRepository staffInterviewPlanRepository;
    @Mock private StaffInterviewScheduleRepository staffInterviewScheduleRepository;
    @Mock private StaffInterviewQuestionRepository staffInterviewQuestionRepository;
    @Mock private StaffInterviewRecordRepository staffInterviewRecordRepository;
    @Mock private UserRepository userRepository;
    @Mock private StaffAccountService staffAccountService;

    @InjectMocks
    private StaffInterviewBoardService staffInterviewBoardService;

    private StaffRecruitment recruitment;
    private StaffApplication application;
    private User president;
    private User reviewer;
    private StaffInterviewQuestion common;
    private StaffInterviewQuestion swQuestion;
    private StaffInterviewQuestion designQuestion;

    @BeforeEach
    void setUp() {
        LocalDateTime now = LocalDateTime.now();
        recruitment = StaffRecruitment.create(2026, 2, "2026-2 운영진 모집", null, null,
                now.minusDays(1), now.plusDays(1));
        recruitment.mergeDepartments(List.of(
                new StaffRecruitmentDepartmentSpec(null, "SW팀", null, 1, true),
                new StaffRecruitmentDepartmentSpec(null, "기획팀", null, 2, true),
                new StaffRecruitmentDepartmentSpec(null, "디자인팀", null, 3, true)), false);
        ReflectionTestUtils.setField(recruitment, "id", RECRUITMENT_ID);
        List<Integer> ids = List.of(SW, PLANNING, DESIGN);
        for (int i = 0; i < ids.size(); i++) {
            ReflectionTestUtils.setField(recruitment.getDepartments().get(i), "id", ids.get(i));
        }
        recruitment.publish();

        application = StaffApplication.submit(recruitment, null, "가지원", "a@example.com", null, null, now);
        ReflectionTestUtils.setField(application, "id", APPLICATION_ID);
        application.addChoice(StaffApplicationChoice.create(recruitment.getDepartments().get(0), 1));
        application.addChoice(StaffApplicationChoice.create(recruitment.getDepartments().get(1), 2));
        recruitment.close("면접", now);

        president = User.createUser(PRESIDENT_ID, "가회장", "president@example.com", "01000000001", "예시 학과");
        reviewer = User.createUser(REVIEWER_ID, "나면접관", "reviewer@example.com", "01000000002", "예시 학과");
        when(userRepository.findById(PRESIDENT_ID)).thenReturn(Optional.of(president));
        when(userRepository.findById(REVIEWER_ID)).thenReturn(Optional.of(reviewer));
        when(staffAccountService.isPresidentTeam(PRESIDENT_ID)).thenReturn(true);

        common = question(1, null, "지원 동기");
        swQuestion = question(2, recruitment.getDepartments().get(0), "써 본 프레임워크");
        designQuestion = question(3, recruitment.getDepartments().get(2), "포트폴리오 설명");

        when(staffRecruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(Optional.of(recruitment));
        when(staffRecruitmentRepository.findByIdForUpdate(RECRUITMENT_ID)).thenReturn(Optional.of(recruitment));
        when(staffApplicationRepository.findDetailById(APPLICATION_ID)).thenReturn(Optional.of(application));
        when(staffInterviewQuestionRepository.findAllByRecruitmentId(RECRUITMENT_ID))
                .thenReturn(List.of(common, swQuestion, designQuestion));
        when(staffInterviewRecordRepository.findExtraQuestionsByApplicationId(APPLICATION_ID)).thenReturn(List.of());
        when(staffInterviewRecordRepository.findRecordByApplicationId(APPLICATION_ID)).thenReturn(Optional.empty());
        when(staffInterviewScheduleRepository.findAssignments(RECRUITMENT_ID)).thenReturn(List.of());
        when(staffInterviewPlanRepository.findByRecruitmentId(RECRUITMENT_ID)).thenReturn(Optional.empty());
    }

    private StaffInterviewQuestion question(int id, StaffRecruitmentDepartment department, String content) {
        StaffInterviewQuestion question = StaffInterviewQuestion.create(recruitment, department, content, id);
        ReflectionTestUtils.setField(question, "id", id);
        return question;
    }

    @Test
    void 미결정_지원자가_있으면_면접_결과를_확정할_수_없다() {
        when(staffApplicationRepository.findAllWithChoicesByRecruitmentId(RECRUITMENT_ID))
                .thenReturn(List.of(application));

        assertThatThrownBy(() -> staffInterviewBoardService.finalizeResults(RECRUITMENT_ID))
                .isInstanceOf(ForifException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.STAFF_INTERVIEW_RESULTS_INCOMPLETE);
        assertThat(recruitment.getInterviewResultsFinalizedAt()).isNull();
    }

    @Test
    void 모든_결과를_정하면_최종_확정하고_상태_변경을_막는다() {
        when(staffApplicationRepository.findAllWithChoicesByRecruitmentId(RECRUITMENT_ID))
                .thenReturn(List.of(application));
        StaffInterviewRecord record = StaffInterviewRecord.create(application, StaffInterviewStatus.PASSED,
                recruitment.getDepartments().get(0));
        when(staffInterviewRecordRepository.findRecordsByRecruitmentId(RECRUITMENT_ID))
                .thenReturn(List.of(record));
        when(staffInterviewRecordRepository.findRecordByApplicationId(APPLICATION_ID))
                .thenReturn(Optional.of(record));

        StaffInterviewBoardDetail board = staffInterviewBoardService.finalizeResults(RECRUITMENT_ID);

        assertThat(board.resultsFinalized()).isTrue();
        assertThat(recruitment.getInterviewResultsFinalizedAt()).isNotNull();
        assertThatThrownBy(() -> staffInterviewBoardService.changeStatus(
                PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, StaffInterviewStatus.FAILED, null))
                .isInstanceOf(ForifException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.STAFF_INTERVIEW_RESULTS_FINALIZED);
    }

    @Test
    void 결과_확정_후에는_답변과_기타_질문을_변경할_수_없다() {
        recruitment.finalizeInterviewResults(LocalDateTime.now());

        assertThatThrownBy(() -> staffInterviewBoardService.saveAnswer(
                PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, 1, "답변"))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.STAFF_INTERVIEW_RESULTS_FINALIZED);
        assertThatThrownBy(() -> staffInterviewBoardService.addExtraQuestion(
                PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, "기타 질문"))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.STAFF_INTERVIEW_RESULTS_FINALIZED);
        assertThatThrownBy(() -> staffInterviewBoardService.updateExtraQuestion(
                PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, 5, null, "답변"))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.STAFF_INTERVIEW_RESULTS_FINALIZED);
        assertThatThrownBy(() -> staffInterviewBoardService.deleteExtraQuestion(
                PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, 5))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.STAFF_INTERVIEW_RESULTS_FINALIZED);

        verifyNoInteractions(staffInterviewRecordRepository);
    }

    @Test
    void 기록지는_공통_질문과_그_지원자의_1지망_2지망_부서_질문만_담는다() {
        StaffInterviewSheetDetail sheet = staffInterviewBoardService.getSheet(PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID);

        assertThat(sheet.status()).isEqualTo(StaffInterviewStatus.BEFORE);
        assertThat(sheet.commonQuestions()).extracting(StaffInterviewSheetDetail.QuestionAnswer::content)
                .containsExactly("지원 동기");
        assertThat(sheet.firstDepartment().departmentName()).isEqualTo("SW팀");
        assertThat(sheet.firstDepartment().questions()).extracting(StaffInterviewSheetDetail.QuestionAnswer::content)
                .containsExactly("써 본 프레임워크");
        assertThat(sheet.secondDepartment().departmentName()).isEqualTo("기획팀");
        // 기획팀 질문이 없으면 빈 목록이고, 지원하지 않은 디자인팀 질문은 보이지 않는다.
        assertThat(sheet.secondDepartment().questions()).isEmpty();
    }

    @Test
    void 처음_상태를_바꾸면_기록을_만든다() {
        staffInterviewBoardService.changeStatus(PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, StaffInterviewStatus.DONE, null);

        ArgumentCaptor<StaffInterviewRecord> saved = ArgumentCaptor.forClass(StaffInterviewRecord.class);
        verify(staffInterviewRecordRepository).saveRecord(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(StaffInterviewStatus.DONE);
    }

    @Test
    void 보드에서는_어느_상태로든_옮길_수_있다() {
        // 합격으로 잘못 옮긴 카드를 면접 전으로 되돌리는 것도 끌어서 한다.
        StaffInterviewRecord record = StaffInterviewRecord.create(
                application, StaffInterviewStatus.PASSED, recruitment.getDepartments().get(0));
        when(staffInterviewRecordRepository.findRecordByApplicationId(APPLICATION_ID)).thenReturn(Optional.of(record));

        staffInterviewBoardService.changeStatus(PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, StaffInterviewStatus.BEFORE, null);

        assertThat(record.getStatus()).isEqualTo(StaffInterviewStatus.BEFORE);
        // 합격이 아니게 되면 배정 부서도 비운다.
        assertThat(record.getPassedDepartment()).isNull();
        verify(staffInterviewRecordRepository, never()).saveRecord(any());
    }

    @Test
    void 합격은_지원자가_고른_부서_중_하나로_배정한다() {
        StaffInterviewSheetDetail sheet = staffInterviewBoardService.changeStatus(
                PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, StaffInterviewStatus.PASSED, PLANNING);

        ArgumentCaptor<StaffInterviewRecord> saved = ArgumentCaptor.forClass(StaffInterviewRecord.class);
        verify(staffInterviewRecordRepository).saveRecord(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(StaffInterviewStatus.PASSED);
        assertThat(saved.getValue().getPassedDepartment().getId()).isEqualTo(PLANNING);
        assertThat(sheet).isNotNull();
    }

    @Test
    void 지망이_둘이면_합격_부서를_꼭_골라야_한다() {
        assertThatThrownBy(() -> staffInterviewBoardService.changeStatus(
                PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, StaffInterviewStatus.PASSED, null))
                .isInstanceOf(ForifException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
        verify(staffInterviewRecordRepository, never()).saveRecord(any());
    }

    @Test
    void 지원자가_고르지_않은_모집_부서에도_합격시킬_수_있다() {
        staffInterviewBoardService.changeStatus(
                PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, StaffInterviewStatus.PASSED, DESIGN);

        ArgumentCaptor<StaffInterviewRecord> saved = ArgumentCaptor.forClass(StaffInterviewRecord.class);
        verify(staffInterviewRecordRepository).saveRecord(saved.capture());
        assertThat(saved.getValue().getPassedDepartment().getId()).isEqualTo(DESIGN);
    }

    @Test
    void 지망이_하나면_부서를_비워도_그_부서로_합격시킨다() {
        StaffApplication single = StaffApplication.submit(recruitmentOpenCopy(), null, "한지망", "s@example.com",
                null, null, LocalDateTime.now());
        ReflectionTestUtils.setField(single, "id", 202);
        ReflectionTestUtils.setField(single, "recruitment", recruitment);
        single.addChoice(StaffApplicationChoice.create(recruitment.getDepartments().get(2), 1));
        when(staffApplicationRepository.findDetailById(202)).thenReturn(Optional.of(single));
        when(staffInterviewRecordRepository.findRecordByApplicationId(202)).thenReturn(Optional.empty());
        when(staffInterviewRecordRepository.findExtraQuestionsByApplicationId(202)).thenReturn(List.of());

        staffInterviewBoardService.changeStatus(PRESIDENT_ID, RECRUITMENT_ID, 202, StaffInterviewStatus.PASSED, null);

        ArgumentCaptor<StaffInterviewRecord> saved = ArgumentCaptor.forClass(StaffInterviewRecord.class);
        verify(staffInterviewRecordRepository).saveRecord(saved.capture());
        assertThat(saved.getValue().getPassedDepartment().getId()).isEqualTo(DESIGN);
    }

    @Test
    void 지원하지_않은_부서의_질문에는_답을_적을_수_없다() {
        when(staffInterviewQuestionRepository.findById(3)).thenReturn(Optional.of(designQuestion));

        assertThatThrownBy(() -> staffInterviewBoardService.saveAnswer(PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, 3, "답"))
                .isInstanceOf(ForifException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_INPUT);
    }

    @Test
    void 답변을_처음_적으면_새로_만들고_비우면_지운다() {
        when(staffInterviewQuestionRepository.findById(1)).thenReturn(Optional.of(common));

        staffInterviewBoardService.saveAnswer(PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, 1, "웹을 만들고 싶습니다.");
        verify(staffInterviewRecordRepository).saveAnswer(any());

        StaffInterviewAnswer saved = StaffInterviewAnswer.create(application, common, president, "웹을 만들고 싶습니다.");
        when(staffInterviewRecordRepository.findAnswer(APPLICATION_ID, 1, PRESIDENT_ID)).thenReturn(Optional.of(saved));
        staffInterviewBoardService.saveAnswer(PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, 1, "   ");
        verify(staffInterviewRecordRepository).deleteAnswer(saved);
    }

    @Test
    void 기타_질문은_그_지원자_뒤에_순서대로_붙는다() {
        StaffInterviewExtraQuestion first = StaffInterviewExtraQuestion.create(application, president, "첫 기타 질문", 1);
        when(staffInterviewRecordRepository.findExtraQuestionsByApplicationId(APPLICATION_ID)).thenReturn(List.of(first));

        staffInterviewBoardService.addExtraQuestion(PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, "두 번째 질문");

        ArgumentCaptor<StaffInterviewExtraQuestion> saved = ArgumentCaptor.forClass(StaffInterviewExtraQuestion.class);
        verify(staffInterviewRecordRepository).saveExtraQuestion(saved.capture());
        assertThat(saved.getValue().getDisplayOrder()).isEqualTo(2);
    }

    @Test
    void 다른_지원자의_기타_질문은_고칠_수_없다() {
        StaffApplication other = StaffApplication.submit(recruitmentOpenCopy(), null, "나지원", "b@example.com",
                null, null, LocalDateTime.now());
        ReflectionTestUtils.setField(other, "id", 999);
        when(staffInterviewRecordRepository.findExtraQuestionById(5))
                .thenReturn(Optional.of(StaffInterviewExtraQuestion.create(other, president, "남의 질문", 1)));

        assertThatThrownBy(() -> staffInterviewBoardService.updateExtraQuestion(
                PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, 5, null, "답"))
                .isInstanceOf(ForifException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.STAFF_INTERVIEW_EXTRA_QUESTION_NOT_FOUND);
    }

    @Test
    void 같은_질문에_다른_면접관이_적어도_기존_답변을_덮어쓰지_않는다() {
        when(staffInterviewQuestionRepository.findById(1)).thenReturn(Optional.of(common));
        StaffInterviewAnswer presidents = StaffInterviewAnswer.create(application, common, president, "회장 기록");
        when(staffInterviewRecordRepository.findAnswer(APPLICATION_ID, 1, PRESIDENT_ID))
                .thenReturn(Optional.of(presidents));

        staffInterviewBoardService.saveAnswer(REVIEWER_ID, RECRUITMENT_ID, APPLICATION_ID, 1, "면접관 기록");

        ArgumentCaptor<StaffInterviewAnswer> saved = ArgumentCaptor.forClass(StaffInterviewAnswer.class);
        verify(staffInterviewRecordRepository).saveAnswer(saved.capture());
        assertThat(saved.getValue().getInterviewer()).isSameAs(reviewer);
        assertThat(presidents.getAnswer()).isEqualTo("회장 기록");
    }

    @Test
    void 기록지에는_조회한_사람의_답변만_나온다() {
        StaffInterviewExtraQuestion extra = extraQuestion(president);
        when(staffInterviewRecordRepository.findAnswersByInterviewer(APPLICATION_ID, PRESIDENT_ID))
                .thenReturn(List.of(StaffInterviewAnswer.create(application, common, president, "회장 기록")));
        when(staffInterviewRecordRepository.findAnswersByInterviewer(APPLICATION_ID, REVIEWER_ID))
                .thenReturn(List.of(StaffInterviewAnswer.create(application, common, reviewer, "면접관 기록")));
        when(staffInterviewRecordRepository.findExtraAnswersByInterviewer(APPLICATION_ID, PRESIDENT_ID))
                .thenReturn(List.of(StaffInterviewExtraAnswer.create(extra, president, "회장 기타")));

        StaffInterviewSheetDetail sheet = staffInterviewBoardService.getSheet(
                REVIEWER_ID, RECRUITMENT_ID, APPLICATION_ID);

        assertThat(sheet.commonQuestions()).extracting(StaffInterviewSheetDetail.QuestionAnswer::answer)
                .containsExactly("면접관 기록");
        // 질문은 함께 보지만 남의 답변은 없고, 남이 만든 질문은 고칠 수 없다.
        assertThat(sheet.extraQuestions()).containsExactly(
                new StaffInterviewSheetDetail.ExtraQuestion(5, "기타 질문", null, false));
    }

    @Test
    void 기타_질문의_답변은_각자_적고_남의_질문_내용은_고칠_수_없다() {
        extraQuestion(president);

        staffInterviewBoardService.updateExtraQuestion(
                REVIEWER_ID, RECRUITMENT_ID, APPLICATION_ID, 5, null, "면접관 기타");

        ArgumentCaptor<StaffInterviewExtraAnswer> saved = ArgumentCaptor.forClass(StaffInterviewExtraAnswer.class);
        verify(staffInterviewRecordRepository).saveExtraAnswer(saved.capture());
        assertThat(saved.getValue().getInterviewer()).isSameAs(reviewer);
        assertThatThrownBy(() -> staffInterviewBoardService.updateExtraQuestion(
                REVIEWER_ID, RECRUITMENT_ID, APPLICATION_ID, 5, "바꾼 질문", null))
                .isInstanceOf(ForifException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INSUFFICIENT_PERMISSION);
    }

    @Test
    void 만든_사람과_회장단은_기타_질문을_고칠_수_있다() {
        StaffInterviewExtraQuestion extra = extraQuestion(reviewer);

        staffInterviewBoardService.updateExtraQuestion(
                REVIEWER_ID, RECRUITMENT_ID, APPLICATION_ID, 5, "만든 사람이 고침", null);
        assertThat(extra.getContent()).isEqualTo("만든 사람이 고침");
        staffInterviewBoardService.updateExtraQuestion(
                PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, 5, "회장이 고침", null);
        assertThat(extra.getContent()).isEqualTo("회장이 고침");
    }

    @Test
    void 남의_기타_질문은_지울_수_없고_다른_면접관의_답변이_있으면_회장단도_지울_수_없다() {
        StaffInterviewExtraQuestion extra = extraQuestion(president);

        assertThatThrownBy(() -> staffInterviewBoardService.deleteExtraQuestion(
                REVIEWER_ID, RECRUITMENT_ID, APPLICATION_ID, 5))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INSUFFICIENT_PERMISSION);

        when(staffInterviewRecordRepository.existsExtraAnswerByOthers(5, PRESIDENT_ID)).thenReturn(true);
        assertThatThrownBy(() -> staffInterviewBoardService.deleteExtraQuestion(
                PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, 5))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.STAFF_INTERVIEW_QUESTION_ANSWERED);
        verify(staffInterviewRecordRepository, never()).deleteExtraQuestion(any());

        StaffInterviewExtraAnswer own = StaffInterviewExtraAnswer.create(extra, president, "내 답변");
        when(staffInterviewRecordRepository.existsExtraAnswerByOthers(5, PRESIDENT_ID)).thenReturn(false);
        when(staffInterviewRecordRepository.findExtraAnswer(5, PRESIDENT_ID)).thenReturn(Optional.of(own));
        staffInterviewBoardService.deleteExtraQuestion(PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, 5);
        verify(staffInterviewRecordRepository).deleteExtraAnswer(own);
        verify(staffInterviewRecordRepository).deleteExtraQuestion(extra);
    }

    private StaffInterviewExtraQuestion extraQuestion(User creator) {
        StaffInterviewExtraQuestion extra = StaffInterviewExtraQuestion.create(application, creator, "기타 질문", 1);
        ReflectionTestUtils.setField(extra, "id", 5);
        when(staffInterviewRecordRepository.findExtraQuestionById(5)).thenReturn(Optional.of(extra));
        when(staffInterviewRecordRepository.findExtraQuestionsByApplicationId(APPLICATION_ID)).thenReturn(List.of(extra));
        return extra;
    }

    @Test
    void 마감_전에는_기록을_바꿀_수_없다() {
        LocalDateTime now = LocalDateTime.now();
        StaffRecruitment open = StaffRecruitment.create(2026, 2, "모집", null, null, now.minusDays(1), now.plusDays(1));
        open.publish();
        when(staffRecruitmentRepository.findById(RECRUITMENT_ID)).thenReturn(Optional.of(open));
        when(staffRecruitmentRepository.findByIdForUpdate(RECRUITMENT_ID)).thenReturn(Optional.of(open));

        assertThatThrownBy(() -> staffInterviewBoardService.changeStatus(
                PRESIDENT_ID, RECRUITMENT_ID, APPLICATION_ID, StaffInterviewStatus.DONE, null))
                .isInstanceOf(ForifException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.STAFF_RECRUITMENT_INVALID_STATUS);
    }

    @Test
    void 보드는_기록이_없는_지원자를_면접_전으로_두고_면접_시각_순으로_놓는다() {
        StaffApplication later = StaffApplication.submit(recruitmentOpenCopy(), null, "늦은지원", "c@example.com",
                null, null, LocalDateTime.now());
        ReflectionTestUtils.setField(later, "recruitment", recruitment);
        ReflectionTestUtils.setField(later, "id", 102);
        when(staffApplicationRepository.findAllWithChoicesByRecruitmentId(RECRUITMENT_ID))
                .thenReturn(List.of(application, later));
        when(staffInterviewRecordRepository.findRecordsByRecruitmentId(RECRUITMENT_ID)).thenReturn(List.of());
        when(staffInterviewScheduleRepository.findAssignments(RECRUITMENT_ID)).thenReturn(List.of(
                StaffInterviewAssignment.create(recruitment, later, LocalDate.of(2026, 12, 1), 540),
                StaffInterviewAssignment.create(recruitment, application, LocalDate.of(2026, 12, 2), 540)));

        StaffInterviewBoardDetail board = staffInterviewBoardService.getBoard(RECRUITMENT_ID);

        assertThat(board.cards()).extracting(StaffInterviewBoardDetail.Card::applicantName)
                .containsExactly("늦은지원", "가지원");
        assertThat(board.cards()).allMatch(card -> card.status() == StaffInterviewStatus.BEFORE);
        assertThat(board.cards().get(1).firstDepartment()).isEqualTo("SW팀");
        assertThat(board.cards().get(1).secondDepartment()).isEqualTo("기획팀");
    }

    private StaffRecruitment recruitmentOpenCopy() {
        LocalDateTime now = LocalDateTime.now();
        StaffRecruitment copy = StaffRecruitment.create(2026, 2, "모집", null, null, now.minusDays(1), now.plusDays(1));
        copy.publish();
        return copy;
    }
}
